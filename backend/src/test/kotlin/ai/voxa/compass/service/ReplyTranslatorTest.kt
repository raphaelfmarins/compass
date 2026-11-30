package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.ReplyField
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import software.amazon.awssdk.awscore.exception.AwsErrorDetails
import software.amazon.awssdk.awscore.exception.AwsServiceException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReplyTranslatorTest {
    private val situation = UUID.randomUUID()
    private val logs = ListAppender<ILoggingEvent>()
    private val logger = LoggerFactory.getLogger(ReplyTranslator::class.java) as Logger

    private fun text(index: Int, words: String = "Write down the dates of the leave in the team calendar, step $index.") =
        Original(ReplyField.NEXT_STEP, "en", words, index)

    @BeforeEach
    fun attach() {
        logs.start()
        logger.addAppender(logs)
    }

    @AfterEach
    fun detach() {
        logger.detachAppender(logs)
    }

    private fun lines() = logs.list.map { it.level to it.formattedMessage }

    @Test
    fun `translates every text, at most parallelism at a time, and logs a complete batch`() {
        val running = AtomicInteger()
        val peak = AtomicInteger()
        val translator = Translator { text, _ ->
            peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            Thread.sleep(50)
            running.decrementAndGet()
            "Notez les dates. ${text.takeLast(2)}"
        }
        val texts = (0 until 6).map(::text)

        val translated = ReplyTranslator(translator, parallelism = 2, timeout = Duration.ofSeconds(5)).translate(texts, Language.FR_FR, situation)

        assertEquals(texts.map { "Notez les dates. ${it.text.takeLast(2)}" }, translated)
        assertTrue(peak.get() in 1..2, "peak ${peak.get()}")
        assertEquals(Level.INFO to "reply_language situation=$situation outcome=complete translated=6 kept=0", lines().last())
        assertTrue(lines().any { it == Level.INFO to "reply_field_foreign_language situation=$situation field=NEXT_STEP index=0 from=en to=fr-FR outcome=translated" })
    }

    @Test
    fun `a blank or still foreign translation is not used`() {
        val translator = Translator { text, _ -> if (text.endsWith("0.")) " " else text }

        val translated = ReplyTranslator(translator, 2, Duration.ofSeconds(5)).translate(listOf(text(0), text(1)), Language.FR_FR, situation)

        assertEquals(listOf(null, null), translated)
        assertTrue(Level.WARN to "reply_field_foreign_language situation=$situation field=NEXT_STEP index=0 from=en to=fr-FR outcome=kept reason=blank" in lines())
        assertTrue(Level.WARN to "reply_field_foreign_language situation=$situation field=NEXT_STEP index=1 from=en to=fr-FR outcome=kept reason=still_foreign" in lines())
        assertEquals(Level.WARN to "reply_language situation=$situation outcome=untranslated translated=0 kept=2", lines().last())
    }

    @Test
    fun `a failed call keeps the text and logs a code, never the message`() {
        val throttled = AwsServiceException.builder().message("secret text").awsErrorDetails(AwsErrorDetails.builder().errorCode("ThrottlingException").build()).build()
        val tooMany = HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "secret text", org.springframework.http.HttpHeaders(), ByteArray(0), null)
        val translator = Translator { text, _ ->
            when {
                text.endsWith("0.") -> throw RuntimeException("wrapped", throttled)
                text.endsWith("1.") -> throw tooMany
                text.endsWith("2.") -> throw IllegalStateException("secret text")
                else -> "Notez les dates."
            }
        }

        val translated = ReplyTranslator(translator, 2, Duration.ofSeconds(5)).translate((0..3).map(::text), Language.FR_FR, situation)

        assertEquals(listOf(null, null, null, "Notez les dates."), translated)
        val kept = lines().filter { it.second.contains("outcome=kept") }.map { it.second.substringAfter("reason=") }
        assertEquals(setOf("error error=ThrottlingException", "error error=429", "error error=IllegalStateException"), kept.toSet())
        assertTrue(lines().none { it.second.contains("secret") })
        assertEquals(Level.WARN to "reply_language situation=$situation outcome=partial translated=1 kept=3", lines().last())
    }

    @Test
    fun `a translation past the timeout is cancelled and the text kept`() {
        val translator = Translator { text, _ ->
            if (text.endsWith("0.")) Thread.sleep(5_000)
            "Notez les dates."
        }

        val started = System.nanoTime()
        val translated = ReplyTranslator(translator, 2, Duration.ofMillis(200)).translate(listOf(text(0), text(1)), Language.FR_FR, situation)

        assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(2))
        assertEquals(listOf(null, "Notez les dates."), translated)
        assertTrue(Level.WARN to "reply_field_foreign_language situation=$situation field=NEXT_STEP index=0 from=en to=fr-FR outcome=kept reason=timeout" in lines())
    }

    @Test
    fun `an interrupted request keeps every text and restores the interrupt flag`() {
        val translator = Translator { _, _ ->
            Thread.sleep(1_000)
            "Notez les dates."
        }

        Thread.currentThread().interrupt()
        val translated = ReplyTranslator(translator, 2, Duration.ofSeconds(5)).translate(listOf(text(0)), Language.FR_FR, null)

        assertTrue(Thread.interrupted(), "interrupt flag restored")
        assertEquals(listOf(null), translated)
        assertTrue(Level.WARN to "reply_field_foreign_language situation=none field=NEXT_STEP index=0 from=en to=fr-FR outcome=kept reason=interrupted" in lines())
    }

    @Test
    fun `nothing to translate makes no call and no log`() {
        val translated = ReplyTranslator({ _, _ -> error("not called") }, 2, Duration.ofSeconds(5)).translate(emptyList(), Language.FR_FR, situation)

        assertTrue(translated.isEmpty())
        assertTrue(lines().isEmpty())
    }
}
