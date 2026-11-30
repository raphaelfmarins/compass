package ai.voxa.compass.worker

import io.temporal.activity.Activity
import io.temporal.common.RetryOptions
import io.temporal.failure.ApplicationFailure
import org.slf4j.LoggerFactory
import java.time.Duration

/**
 * Task queue of the activities that call the embeddings service. Its worker runs few of them at a time, so bulk
 * uploads and publishes queue instead of overloading the service (questions skip the queue: the api calls it directly).
 */
const val EMBEDDINGS_TASK_QUEUE = "compass-embeddings"

/**
 * Steps whose errors the Admin cannot fix: they retry with backoff until they succeed, and alert the tech team when
 * they keep failing (see [alertingWhenStuck]).
 */
object UntilDone {
    val RETRY: RetryOptions = RetryOptions.newBuilder()
        .setInitialInterval(Duration.ofSeconds(10))
        .setBackoffCoefficient(2.0)
        .setMaximumInterval(Duration.ofMinutes(5))
        .setMaximumAttempts(0)
        .build()

    /** With [RETRY], attempt 6 starts after about 5 minutes of failures (10 + 20 + 40 + 80 + 160 s). */
    const val STUCK_ATTEMPT = 6

    fun isStuck(attempt: Int) = attempt >= STUCK_ATTEMPT
}

private val log = LoggerFactory.getLogger(UntilDone::class.java)

/**
 * Runs an activity [step] retried by [UntilDone.RETRY]. A failure is logged with the stable event `<event>_retry`
 * (WARN), or `<event>_stuck` (ERROR, which alerts) once the step has kept failing for about 5 minutes. Only ids and the
 * error type are logged, never rule text or personal data. Failures that end the step on purpose are not logged.
 */
fun <T> alertingWhenStuck(event: String, id: Any, step: () -> T): T = try {
    step()
} catch (e: RuntimeException) {
    if (e is ApplicationFailure && e.isNonRetryable) throw e
    val attempt = Activity.getExecutionContext().info.attempt
    if (UntilDone.isStuck(attempt)) {
        log.error("event={}_stuck id={} attempt={} error={}", event, id, attempt, e.javaClass.simpleName)
    } else {
        log.warn("event={}_retry id={} attempt={} error={}", event, id, attempt, e.javaClass.simpleName)
    }
    throw e
}
