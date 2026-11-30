package ai.voxa.compass.controller

import ai.voxa.compass.domain.StateConflict
import ai.voxa.compass.domain.policy.RejectionReason
import ai.voxa.compass.service.FileRejectedException
import ai.voxa.compass.service.ForbiddenException
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ProblemsTest {
    private fun statusAndCode(e: Exception) = problemOf(e).let { it.status to it.properties?.get("code") }

    @Test
    fun `a broken state rule is a conflict with its own code`() {
        assertEquals(409 to "BLOCKED_FILES", statusAndCode(StateConflict(StateConflict.Code.BLOCKED_FILES, "blocked")))
    }

    @Test
    fun `any other illegal state is a bug, not a conflict`() {
        assertEquals(500 to "INTERNAL_SERVER_ERROR", statusAndCode(IllegalStateException("The model returned no output")))
    }

    @Test
    fun `a rejected file has the status of its reason`() {
        assertEquals(413 to "FILE_REJECTED", statusAndCode(FileRejectedException(RejectionReason.TOO_LARGE)))
        assertEquals(415 to "FILE_REJECTED", statusAndCode(FileRejectedException(RejectionReason.UNSUPPORTED_TYPE)))
        assertEquals(422 to "FILE_REJECTED", statusAndCode(FileRejectedException(RejectionReason.MACROS)))
        assertEquals("MACROS", problemOf(FileRejectedException(RejectionReason.MACROS)).properties?.get("reason"))
    }

    @Test
    fun `other expected failures are coded by their status`() {
        assertEquals(400 to "BAD_REQUEST", statusAndCode(IllegalArgumentException("Pages start at 1")))
        assertEquals(403 to "FORBIDDEN", statusAndCode(ForbiddenException("Not a manager of this company")))
    }
}
