package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Blocked files, the coverage gap and the publish guard. */
class PolicyGuardTest {
    private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
    private val policy = Policy("acme", clock)
    private val topic = CoverageGap.HR_CONTACT_TOPIC
    private val contact = "Email people-care@varanda.example."

    private fun rule(topic: String, country: String, text: String, file: String) = Rule(topic, Scope(country), text, file)

    private fun uploadProcessed(name: String, vararg rules: Rule) {
        policy.addFiles(files(name))
        policy.markProcessed(name, rules.toList())
    }

    @Test
    fun `a blocked file blocks publishing until it is removed`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"), rule(topic, "BR", contact, "handbook.pdf"))
        policy.addFiles(files("scan.pdf"))
        policy.markBlocked("scan.pdf", BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS, 3))

        val error = assertThrows<IllegalStateException> { policy.publish() }
        assertEquals("Remove or replace blocked files to publish", error.message)

        policy.removeFile("scan.pdf")
        policy.publish()
        assertNotNull(policy.liveVersion("BR"))
    }

    @Test
    fun `a blocked file has no rules and its finding as message`() {
        policy.addFiles(files("scan.pdf"))
        policy.markBlocked("scan.pdf", BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS, 3))

        val file = policy.draft!!.files.single()
        assertEquals(FileStatus.BLOCKED, file.status)
        assertEquals("Hidden instructions found on page 3", file.blockReason?.message)
        assertTrue(file.rules.isEmpty())
        assertEquals("Malware detected", BlockReason.MALWARE.message)
        assertEquals("Hidden instructions found", BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS).message)
        assertTrue(BlockReason.MALWARE.deletesOriginal)
        assertThrows<IllegalArgumentException> { BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS, 0) }
    }

    @Test
    fun `unsafe links are kept on the file`() {
        policy.addFiles(files("handbook.pdf"))

        policy.recordUnsafeLinks("handbook.pdf", listOf("http://phish.example", "http://phish.example"))

        assertEquals(listOf("http://phish.example"), policy.draft!!.files.single().unsafeLinks)
    }

    @Test
    fun `the gap is checked only once every file is done`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"))
        policy.addFiles(files("contacts.pdf"))

        assertNull(policy.coverageGap())

        policy.markFailed("contacts.pdf", "Could not read text from this file")
        assertEquals(setOf("BR"), policy.coverageGap()?.missingCountries)
    }

    @Test
    fun `publishing with a gap needs a fix`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"))

        val error = assertThrows<IllegalStateException> { policy.publish() }

        assertEquals("Choose how managers reach HR for sensitive cases before publishing", error.message)
        assertNull(policy.liveVersion("BR"))
    }

    @Test
    fun `setting the contact here closes the gap and publishes in one step`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"))

        policy.publish(gapFix = GapFix.SetHere("#people-care"))

        val live = policy.liveVersion("BR")!!
        val set = live.rules.active.single { it.topic == topic }
        assertEquals(RuleOrigin.ADMIN, set.origin)
        assertEquals("#people-care", set.text)
    }

    @Test
    fun `keeping the previous version's contact marks the rule as kept`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"), rule(topic, "BR", contact, "handbook.pdf"))
        policy.publish()
        val previousFile = policy.liveVersion("BR")!!.files.single()
        policy.addFiles(files("handbook.pdf"))
        policy.markProcessed("handbook.pdf", listOf(rule("vacation", "BR", "35 days", "handbook.pdf")))
        assertEquals(contact, policy.coverageGap()?.previousContact)

        policy.publish(gapFix = GapFix.KeepPrevious)

        val kept = policy.liveVersion("BR")!!.rules.active.single { it.topic == topic }
        assertEquals(RuleOrigin.PREVIOUS_VERSION, kept.origin)
        assertEquals(previousFile.id, kept.sourceFileId)
        assertEquals(contact, kept.text)
    }

    @Test
    fun `a fixed contact carries over to the next draft until a file covers it`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"))
        policy.publish(gapFix = GapFix.SetHere("#people-care"))

        policy.addFiles(files("pto.pdf"))
        policy.markProcessed("pto.pdf", listOf(rule("pto", "BR", "1 day a month", "pto.pdf")))
        assertNull(policy.coverageGap())
        assertTrue(policy.changesAgainstLive("BR").removed.isEmpty())

        policy.addFiles(files("contacts.pdf"))
        policy.markProcessed("contacts.pdf", listOf(rule(topic, "BR", contact, "contacts.pdf")))
        assertEquals(contact, policy.draft!!.rules.active.single { it.topic == topic }.text)
    }

    @Test
    fun `kept rules show as kept in changes against live, not as added`() {
        uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"), rule(topic, "BR", contact, "handbook.pdf"))
        policy.publish()
        policy.addFiles(files("handbook.pdf"))
        policy.markProcessed("handbook.pdf", listOf(rule("vacation", "BR", "35 days", "handbook.pdf")))
        policy.publish(gapFix = GapFix.KeepPrevious, scheduled = mapOf("BR" to clock.now.plusSeconds(3600)))

        val rollingOut = policy.allVersions.last()
        val changes = policy.changesAgainstLive("BR", rollingOut)

        assertEquals(listOf(topic), changes.kept.map { it.topic })
        assertTrue(changes.added.isEmpty())
        assertEquals(listOf("vacation"), changes.changed.map { it.after.topic })
    }
}
