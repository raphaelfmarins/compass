package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.TextLanguage
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A rule shown in the Admin's language, machine-translated from [from] (en, pt or fr), for reference only. */
data class RuleTranslation(val from: String, val text: String)

/** Rule translations, stored once per rule and language. */
interface RuleTranslationStore {
    fun find(ruleIds: Collection<UUID>, language: Language): Map<UUID, String>

    fun save(ruleId: UUID, language: Language, text: String)
}

/**
 * Translates the rules of a list written in another language than the Admin's, with the source document view's
 * [Translator]. Stored translations are reused; new ones run [parallelism] at a time and the list waits at most
 * [timeout] for them. A rule whose translation fails or is late is shown in its original text; a late one is still
 * stored when it finishes, for the next request. Rule text is never logged.
 */
class RuleTranslationService(
    private val translator: Translator,
    private val store: RuleTranslationStore,
    parallelism: Int,
    private val timeout: Duration,
) : AutoCloseable {
    private val log = LoggerFactory.getLogger(javaClass)
    private val executor = Executors.newFixedThreadPool(parallelism, Thread.ofVirtual().name("rule-translation-", 0).factory())
    private val inFlight = ConcurrentHashMap<Pair<UUID, Language>, CompletableFuture<String?>>()

    fun translate(rules: Collection<Rule>, language: Language): Map<UUID, RuleTranslation> {
        val foreign = rules.distinctBy { it.id }
            .mapNotNull { rule -> TextLanguage.foreignTo(rule.text, language)?.let { rule to it } }
        if (foreign.isEmpty()) return emptyMap()
        val from = foreign.associate { (rule, source) -> rule.id to source }
        val stored = storedTranslations(from.keys, language)
        val deadline = System.nanoTime() + timeout.toNanos()
        val fresh = foreign.filter { (rule) -> rule.id !in stored }
            .map { (rule) -> rule.id to translation(rule, language) }
            .mapNotNull { (id, future) -> await(future, deadline)?.let { id to it } }
        return (stored + fresh).mapValues { (id, text) -> RuleTranslation(from.getValue(id), text) }
    }

    override fun close() = executor.close()

    private fun storedTranslations(ruleIds: Set<UUID>, language: Language): Map<UUID, String> = try {
        store.find(ruleIds, language)
    } catch (e: RuntimeException) {
        log.warn("Could not read rule translations: {}", e.javaClass.simpleName)
        emptyMap()
    }

    /** The translation of [rule] already running, else a new one. */
    private fun translation(rule: Rule, language: Language): CompletableFuture<String?> {
        val key = rule.id to language
        val future = CompletableFuture<String?>()
        inFlight.putIfAbsent(key, future)?.let { return it }
        executor.execute {
            try {
                future.complete(translateAndStore(rule, language))
            } finally {
                inFlight.remove(key, future)
            }
        }
        return future
    }

    private fun translateAndStore(rule: Rule, language: Language): String? {
        val text = try {
            translator.translate(rule.text, language).trim().takeIf { it.isNotEmpty() }
        } catch (e: RuntimeException) {
            log.warn("Could not translate rule {}: {}", rule.id, e.javaClass.simpleName)
            null
        }
        text?.let { save(rule.id, language, it) }
        return text
    }

    private fun save(ruleId: UUID, language: Language, text: String) {
        try {
            store.save(ruleId, language, text)
        } catch (e: RuntimeException) {
            log.warn("Could not store the translation of rule {}: {}", ruleId, e.javaClass.simpleName)
        }
    }

    private fun await(future: CompletableFuture<String?>, deadline: Long): String? = try {
        future.get(maxOf(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)
    } catch (_: TimeoutException) {
        null
    } catch (_: ExecutionException) {
        null
    }
}
