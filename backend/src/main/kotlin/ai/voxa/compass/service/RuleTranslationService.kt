package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.TextLanguage
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** A rule shown in the Admin's language, machine-translated from [from] (en, pt or fr), for reference only. */
data class RuleTranslation(val from: String, val text: String)

/** Rule translations, stored once per rule and language. */
interface RuleTranslationStore {
    fun find(ruleIds: Collection<UUID>, language: Language): Map<UUID, String>

    fun save(ruleId: UUID, language: Language, text: String)
}

/** Translations a list can show now, and the rules whose translation is still being produced. */
data class RuleTranslations(val done: Map<UUID, RuleTranslation>, val pending: Set<UUID>)

/**
 * Translates the rules of a list written in another language than the Admin's, with the source document view's
 * [Translator]. A list never waits on the model: it gets the stored translations, and the missing ones are produced in
 * the background, [parallelism] at a time and once per rule and language however many lists ask, and stored for a
 * later request. A failed translation is not stored, so a later request tries again. Rule text is never logged.
 */
class RuleTranslationService(
    private val translator: Translator,
    private val store: RuleTranslationStore,
    parallelism: Int,
) : AutoCloseable {
    private val log = LoggerFactory.getLogger(javaClass)
    private val executor = Executors.newFixedThreadPool(parallelism, Thread.ofVirtual().name("rule-translation-", 0).factory())
    private val inFlight = ConcurrentHashMap.newKeySet<Pair<UUID, Language>>()

    fun translate(rules: Collection<Rule>, language: Language): RuleTranslations {
        val foreign = rules.distinctBy { it.id }
            .mapNotNull { rule -> TextLanguage.foreignTo(rule.text, language)?.let { rule to it } }
        if (foreign.isEmpty()) return RuleTranslations(emptyMap(), emptySet())
        val from = foreign.associate { (rule, source) -> rule.id to source }
        val stored = storedTranslations(from.keys, language)
        val missing = foreign.map { it.first }.filter { it.id !in stored }
        missing.forEach { translateInBackground(it, language) }
        return RuleTranslations(
            done = stored.mapValues { (id, text) -> RuleTranslation(from.getValue(id), text) },
            pending = missing.map { it.id }.toSet(),
        )
    }

    override fun close() = executor.close()

    private fun storedTranslations(ruleIds: Set<UUID>, language: Language): Map<UUID, String> = try {
        store.find(ruleIds, language)
    } catch (e: RuntimeException) {
        log.warn("Could not read rule translations: {}", e.javaClass.simpleName)
        emptyMap()
    }

    /** Starts translating [rule] unless it is already being translated. */
    private fun translateInBackground(rule: Rule, language: Language) {
        val key = rule.id to language
        if (!inFlight.add(key)) return
        try {
            executor.execute {
                try {
                    translateAndStore(rule, language)
                } finally {
                    inFlight.remove(key)
                }
            }
        } catch (e: RejectedExecutionException) {
            inFlight.remove(key)
            log.warn("Could not start the translation of rule {}: {}", rule.id, e.javaClass.simpleName)
        }
    }

    private fun translateAndStore(rule: Rule, language: Language) {
        val text = try {
            translator.translate(rule.text, language).trim().takeIf { it.isNotEmpty() }
        } catch (e: RuntimeException) {
            log.warn("Could not translate rule {}: {}", rule.id, e.javaClass.simpleName)
            null
        }
        text?.let { save(rule.id, language, it) }
    }

    private fun save(ruleId: UUID, language: Language, text: String) {
        try {
            store.save(ruleId, language, text)
        } catch (e: RuntimeException) {
            log.warn("Could not store the translation of rule {}: {}", ruleId, e.javaClass.simpleName)
        }
    }
}
