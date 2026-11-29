package ai.voxa.compass.controller

import ai.voxa.compass.domain.assist.AnswerUnavailableException
import ai.voxa.compass.service.AssistStep
import ai.voxa.compass.service.ForbiddenException
import ai.voxa.compass.service.NotFoundException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Streams a reply as server-sent events: `progress` per pipeline step, then one `message` or `error` (a problem).
 * While the reply is being built, a comment line every [heartbeat] keeps proxies from closing a silent stream.
 * The work runs on a virtual thread; nothing of the conversation is logged.
 */
@Component
class ReplyStream(
    @Qualifier("applicationTaskExecutor") private val executor: AsyncTaskExecutor,
    @Value("\${compass.reply-stream.heartbeat}") private val heartbeat: Duration,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val heartbeats = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("reply-heartbeat").factory())

    /** Runs [work] with a progress callback and a way to send extra events; its result is the `message` event. */
    fun stream(work: (progress: (AssistStep) -> Unit, send: (String, Any) -> Unit) -> Any): SseEmitter {
        val emitter = SseEmitter(TIMEOUT.toMillis())
        executor.execute {
            val send = { name: String, data: Any -> emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON)) }
            val beating = heartbeats.scheduleAtFixedRate(
                { runCatching { emitter.send(SseEmitter.event().comment(HEARTBEAT)) } },
                heartbeat.toMillis(),
                heartbeat.toMillis(),
                TimeUnit.MILLISECONDS,
            )
            try {
                val message = work({ send("progress", mapOf("step" to it.name)) }, send)
                send("message", message)
            } catch (e: IOException) {
                // AsyncRequestNotUsableException and the like: the client went away, so the reply is simply cancelled.
                log.debug("Reply cancelled, client gone: {}", e.javaClass.simpleName)
            } catch (e: Exception) {
                // The client may have gone away; there is nobody left to tell.
                runCatching { send("error", problem(e)) }
            } finally {
                beating.cancel(false)
                emitter.complete()
            }
        }
        return emitter
    }

    private fun problem(e: Exception): ProblemDetail = when (e) {
        is NotFoundException -> ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.message)
        is ForbiddenException -> ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.message)
        is IllegalArgumentException -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.message)
        is IllegalStateException -> ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.message)
        is AnswerUnavailableException -> ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Compass could not answer right now. Try again.")
        else -> {
            log.error("Reply failed: {}", e.javaClass.simpleName)
            ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR)
        }
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofMinutes(2)
        const val HEARTBEAT = "keep-alive"
    }
}
