package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.ReplyLanguage
import ai.voxa.compass.domain.situation.Original
import org.slf4j.LoggerFactory
import org.springframework.web.client.RestClientResponseException
import software.amazon.awssdk.awscore.exception.AwsServiceException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Translates the reply texts the model wrote in another language than the manager's ([ReplyLanguage]): one model call
 * per text, at most [parallelism] at a time, each given until [timeout] after the batch starts. A text whose
 * translation failed, timed out, came back blank or still in another language is kept as written (null), so a
 * translation problem never fails a reply. Each text and the batch are logged with ids and codes only, never text: a
 * kept text and a batch with kept texts at WARN.
 */
class ReplyTranslator(private val translator: Translator, parallelism: Int, private val timeout: Duration) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val pool = Executors.newFixedThreadPool(parallelism, Thread.ofVirtual().name("reply-translation-", 0).factory())

    fun translate(texts: List<Original>, language: Language, situationId: UUID?): List<String?> {
        if (texts.isEmpty()) return emptyList()
        val situation = situationId?.toString() ?: "none"
        val deadline = System.nanoTime() + timeout.toNanos()
        val calls = texts.map { text -> pool.submit<String> { translator.translate(text.text, language) } }
        val outcomes = texts.zip(calls).map { (text, call) -> outcome(call, deadline, language).also { log(it, text, language, situation) } }
        val kept = outcomes.count { it is Outcome.Kept }
        val batch = when (kept) {
            0 -> "complete"
            outcomes.size -> "untranslated"
            else -> "partial"
        }
        val line = "reply_language situation={} outcome={} translated={} kept={}"
        if (kept > 0) log.warn(line, situation, batch, outcomes.size - kept, kept) else log.info(line, situation, batch, outcomes.size - kept, kept)
        return outcomes.map { (it as? Outcome.Translated)?.text }
    }

    private fun outcome(call: Future<String>, deadline: Long, language: Language): Outcome {
        val translation = try {
            call.get((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
        } catch (e: TimeoutException) {
            call.cancel(true)
            return Outcome.Kept("timeout")
        } catch (e: InterruptedException) {
            call.cancel(true)
            Thread.currentThread().interrupt()
            return Outcome.Kept("interrupted")
        } catch (e: ExecutionException) {
            return Outcome.Kept("error", errorCode(e.cause ?: e))
        } catch (e: Exception) {
            return Outcome.Kept("error", errorCode(e))
        }
        return when {
            translation.isNullOrBlank() -> Outcome.Kept("blank")
            ReplyLanguage.foreignLanguage(translation, language) != null -> Outcome.Kept("still_foreign")
            else -> Outcome.Translated(translation)
        }
    }

    private fun log(outcome: Outcome, text: Original, language: Language, situation: String) {
        val ids = "reply_field_foreign_language situation=$situation field=${text.field} index=${text.index} from=${text.from} to=${language.tag}"
        when (outcome) {
            is Outcome.Translated -> log.info("{} outcome=translated", ids)
            is Outcome.Kept -> log.warn("{} outcome=kept reason={}{}", ids, outcome.reason, outcome.error?.let { " error=$it" }.orEmpty())
        }
    }

    /** A code that tells why a call failed without its message: the AWS error code, the HTTP status, else the type. */
    private fun errorCode(error: Throwable): String {
        val causes = generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }.toList()
        return causes.firstNotNullOfOrNull { (it as? AwsServiceException)?.awsErrorDetails()?.errorCode() }
            ?: causes.firstNotNullOfOrNull { (it as? RestClientResponseException)?.statusCode?.value()?.toString() }
            ?: error.javaClass.simpleName
    }

    private sealed interface Outcome {
        data class Translated(val text: String) : Outcome

        data class Kept(val reason: String, val error: String? = null) : Outcome
    }
}
