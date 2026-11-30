package ai.voxa.compass.worker

import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UntilDoneTest {
    @Test
    fun `retries never give up`() {
        assertEquals(0, UntilDone.RETRY.maximumAttempts)
    }

    @Test
    fun `a step is stuck once its retries have waited about 5 minutes`() {
        val waitedBeforeStuck = (1 until UntilDone.STUCK_ATTEMPT).sumOf { attempt ->
            minOf(UntilDone.RETRY.initialInterval.multipliedBy(1L shl (attempt - 1)), UntilDone.RETRY.maximumInterval).seconds
        }

        assertEquals(Duration.ofSeconds(310).seconds, waitedBeforeStuck)
        assertFalse(UntilDone.isStuck(UntilDone.STUCK_ATTEMPT - 1))
        assertTrue(UntilDone.isStuck(UntilDone.STUCK_ATTEMPT))
    }
}
