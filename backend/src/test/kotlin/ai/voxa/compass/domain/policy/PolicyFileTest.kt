package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

class PolicyFileTest {
    @Test
    fun `new file is queued with no progress`() {
        val file = PolicyFile("handbook.pdf")

        assertEquals(FileStatus.QUEUED, file.status)
        assertEquals(0, file.progress)
    }

    @Test
    fun `processing updates status and progress`() {
        val file = PolicyFile("handbook.pdf").processing(40)

        assertEquals(FileStatus.PROCESSING, file.status)
        assertEquals(40, file.progress)
    }

    @Test
    fun `progress must be between 0 and 100`() {
        assertThrows<IllegalArgumentException> { PolicyFile("handbook.pdf").processing(101) }
        assertThrows<IllegalArgumentException> { PolicyFile("handbook.pdf").processing(-1) }
    }

    @Test
    fun `processed file is complete and holds its rules`() {
        val rule = Rule("vacation", Scope("BR"), "30 days", "handbook.pdf")

        val file = PolicyFile("handbook.pdf").processing(50).processed(listOf(rule))

        assertEquals(FileStatus.PROCESSED, file.status)
        assertEquals(100, file.progress)
        assertEquals(listOf(rule), file.rules)
    }

    @Test
    fun `processed rules must come from the file itself`() {
        val foreign = Rule("vacation", Scope("BR"), "30 days", "other.pdf")

        assertThrows<IllegalArgumentException> { PolicyFile("handbook.pdf").processed(listOf(foreign)) }
    }

    @Test
    fun `failed file keeps its progress`() {
        val file = PolicyFile("handbook.pdf").processing(30).failed()

        assertEquals(FileStatus.FAILED, file.status)
        assertEquals(30, file.progress)
    }
}
