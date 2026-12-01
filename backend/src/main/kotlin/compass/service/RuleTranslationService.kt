package compass.service

import compass.domain.access.Language
import compass.domain.policy.Rule
import compass.domain.policy.TextLanguage
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** A rule shown in the Admin's language, machine-translated from [from] (en, pt or fr), for reference only. */
data class RuleTranslation(val from: String, val text: String)

/** Rule translations, stored once per rule and language. */
interface RuleTranslationStore {
    fun find(ruleIds: Collection<UUID>, language: Language): Map<UUID, String>

    fun save(ruleId: UUID, language: Language, text: String)

    /** Gives rule [to] the stored translations of the rules [from], for each language it has none in. */
    fun copy(from: Collection<UUID>, to: UUID)
}

/** Not a single translation could be made: the model is likely unavailable, so the step is worth retrying. */
class TranslationUnavailableException : RuntimeException("No rule could be translated")

/** Some missing translations could not be made (e.g. the model throttled), so the step is worth retrying. */
class TranslationIncompleteException(failed: Int) : RuntimeException("$failed rule translations could not be made")

/** What [RuleTranslationService.fillMissing] did: translations [stored], and missing ones whose model call [failed]. */
data class TranslationFill(val stored: Int, val failed: Int)

/**
 * Rule translations into the UI languages, with the source document view's [Translator]. Rules are translated while
 * their file is processed ([translate]), at publish or by the backfill ([fillMissing]), [parallelism] model calls at a
 * time; lists only read what is stored ([stored]). A failed translation is left out, so the rule shows in its original
 * language.
 * Rule text is never logged.
 */
class RuleTranslationService(
    private val translator: Translator,
    private val store: RuleTranslationStore,
    private val parallelism: Int,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** The stored translations into [language] of the rules written in another language; never calls the model. */
    fun stored(rules: Collection<Rule>, language: Language): Map<UUID, RuleTranslation> {
        val from = rules.mapNotNull { rule -> TextLanguage.foreignTo(rule.text, language)?.let { rule.id to it } }.toMap()
        if (from.isEmpty()) return emptyMap()
        val stored = try {
            store.find(from.keys, language)
        } catch (e: RuntimeException) {
            log.warn("Could not read rule translations: {}", e.javaClass.simpleName)
            emptyMap()
        }
        return stored.mapValues { (id, text) -> RuleTranslation(from.getValue(id), text) }
    }

    /**
     * Each text translated into every UI language other than its own (none when its language is unclear), calling
     * [afterCall] with the calls done and their total after each one. Fails with [TranslationUnavailableException]
     * when every call failed.
     */
    fun translate(texts: List<String>, afterCall: (done: Int, total: Int) -> Unit = { _, _ -> }): List<Map<Language, String>> {
        val jobs = texts.flatMapIndexed { index, text -> targets(text).map { Job(index, text, it) } }
        val translated = jobs.zip(run(jobs, afterCall))
            .mapNotNull { (job, text) -> text?.let { job to it } }
            .groupBy({ (job) -> job.index }, { (job, text) -> job.language to text })
        return texts.indices.map { translated[it].orEmpty().toMap() }
    }

    /** Translates and stores the missing translations of [rules]; safe to re-run. */
    fun fillMissing(rules: Collection<Rule>, afterCall: () -> Unit = {}): TranslationFill {
        val distinct = rules.distinctBy { it.id }
        val missing = Language.entries.flatMap { language ->
            val foreign = distinct.filter { language in targets(it.text) }
            val stored = if (foreign.isEmpty()) emptySet() else store.find(foreign.map { it.id }, language).keys
            foreign.filter { it.id !in stored }.map { it to language }
        }
        val jobs = missing.mapIndexed { index, (rule, language) -> Job(index, rule.text, language) }
        val translated = missing.zip(run(jobs) { _, _ -> afterCall() }).mapNotNull { (pair, text) -> text?.let { pair to it } }
        translated.forEach { (pair, text) -> store.save(pair.first.id, pair.second, text) }
        return TranslationFill(stored = translated.size, failed = missing.size - translated.size)
    }

    /**
     * Gives each of [newRules] (made from other rules under new ids, e.g. kept at publish) the stored translations of
     * the [existing] rules with the same text, hence the same source language; never calls the model.
     */
    fun copyToCopies(newRules: Collection<Rule>, existing: Collection<Rule>) {
        newRules.forEach { rule ->
            val sources = existing.filter { it.text == rule.text && it.id != rule.id }.map { it.id }.distinct()
            if (sources.isNotEmpty()) store.copy(sources, rule.id)
        }
    }

    private data class Job(val index: Int, val text: String, val language: Language)

    /** The UI languages [text] is translated into: every one but its own, or none when its language is unclear. */
    private fun targets(text: String): List<Language> {
        val source = TextLanguage.detect(text) ?: return emptyList()
        return Language.entries.filter { it.tag.substringBefore('-') != source }
    }

    /**
     * Runs the jobs [parallelism] at a time, one model call per distinct text and language (the per-country copies of a
     * global rule share their text); a failed or blank translation is null.
     */
    private fun run(jobs: List<Job>, afterCall: (Int, Int) -> Unit): List<String?> {
        val calls = jobs.map { it.text to it.language }.distinct()
        if (calls.isEmpty()) return emptyList()
        val executor = Executors.newFixedThreadPool(parallelism, Thread.ofVirtual().name("rule-translation-", 0).factory())
        try {
            val futures = calls.map { (text, language) -> executor.submit(Callable { translated(text, language) }) }
            val results = futures.mapIndexed { index, future -> future.get().also { afterCall(index + 1, calls.size) } }
            if (results.all { it == null }) throw TranslationUnavailableException()
            val byCall = calls.zip(results).toMap()
            return jobs.map { byCall[it.text to it.language] }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun translated(text: String, language: Language): String? = try {
        translator.translate(text, language).trim().takeIf { it.isNotEmpty() }
    } catch (e: RuntimeException) {
        log.warn("Could not translate a rule into {}: {}", language.tag, e.javaClass.simpleName)
        null
    }
}
