package ai.voxa.compass.controller

import ai.voxa.compass.service.AssistStep
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReplyStreamTest {
    private val stream = ReplyStream(SimpleAsyncTaskExecutor().apply { setVirtualThreads(true) }, Duration.ofMillis(50))
    private val logs = ListAppender<ILoggingEvent>()
    private val logger = LoggerFactory.getLogger(ReplyStream::class.java) as Logger

    @RestController
    inner class Replies {
        @GetMapping("/slow")
        fun slow() = stream.stream { progress, _ ->
            progress(AssistStep.CONTEXT)
            Thread.sleep(300)
            mapOf("text" to "done")
        }

        @GetMapping("/gone")
        fun gone() = stream.stream { _, _ -> throw AsyncRequestNotUsableException("Response not usable after response errors.") }

        @GetMapping("/broken")
        fun broken() = stream.stream { _, _ -> throw UnsupportedOperationException("unexpected") }
    }

    private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(Replies()).build()

    @BeforeEach
    fun captureLogs() {
        logs.start()
        logger.addAppender(logs)
    }

    @AfterEach
    fun releaseLogs() = logger.detachAppender(logs).let { }

    private fun body(path: String): String {
        val started = mvc.perform(get(path)).andReturn()
        return mvc.perform(asyncDispatch(started)).andReturn().response.contentAsString
    }

    @Test
    fun `a slow reply carries heartbeat comments between its events`() {
        val body = body("/slow")

        assertTrue(body.startsWith("event:progress"), body)
        assertTrue(body.contains(":keep-alive"), body)
        assertTrue(body.indexOf(":keep-alive") < body.indexOf("event:message"), body)
        assertTrue(body.trimEnd().endsWith("""{"text":"done"}"""), body)
    }

    @Test
    fun `a client that went away cancels the reply without an error`() {
        assertEquals("", body("/gone"))

        assertTrue(logs.list.none { it.level == Level.ERROR }, logs.list.toString())
    }

    @Test
    fun `an unexpected failure is reported and logged as an error`() {
        assertTrue(body("/broken").contains("event:error"))

        assertTrue(logs.list.any { it.level == Level.ERROR && it.formattedMessage == "Reply failed: UnsupportedOperationException" })
    }
}
