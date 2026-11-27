package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PolicyTest {
    private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
    private val policy = Policy("acme", clock)

    private val nextWeek get() = clock.now.plus(Duration.ofDays(7))

    private fun rule(topic: String, country: String, text: String, file: String, contractType: String? = null) =
        Rule(topic, Scope(country, contractType), text, file)

    private fun uploadProcessed(name: String, vararg rules: Rule) {
        policy.addFiles(listOf(name))
        policy.markProcessed(name, rules.toList())
    }

    private fun publishVersion(vararg rules: Rule, scheduled: Map<String, Instant> = emptyMap()) {
        uploadProcessed("handbook.pdf", *rules)
        policy.publish(scheduled)
    }

    @Nested
    inner class Draft {
        @Test
        fun `adding files creates a draft when none exists`() {
            assertNull(policy.draft)

            policy.addFiles(listOf("handbook.pdf", "benefits.pdf"))

            val draft = assertNotNull(policy.draft)
            assertEquals(1, draft.number)
            assertEquals(listOf("handbook.pdf", "benefits.pdf"), draft.files.map { it.name })
            assertTrue(draft.files.all { it.status == FileStatus.QUEUED })
        }

        @Test
        fun `adding more files reuses the existing draft`() {
            policy.addFiles(listOf("handbook.pdf"))
            val draft = policy.draft

            policy.addFiles(listOf("benefits.pdf"))

            assertEquals(draft, policy.draft)
            assertEquals(listOf("handbook.pdf", "benefits.pdf"), policy.draft!!.files.map { it.name })
        }

        @Test
        fun `adding no files is rejected`() {
            assertThrows<IllegalArgumentException> { policy.addFiles(emptyList()) }
        }

        @Test
        fun `draft progress is the average of its files`() {
            policy.addFiles(listOf("a.pdf", "b.pdf", "c.pdf"))
            policy.startProcessing("a.pdf", 50)
            policy.markProcessed("b.pdf", emptyList())

            assertEquals(50, policy.draft!!.progress)
        }

        @Test
        fun `publishing requires every file to be processed`() {
            policy.addFiles(listOf("a.pdf", "b.pdf"))
            policy.markProcessed("a.pdf", listOf(rule("vacation", "BR", "30 days", "a.pdf")))
            policy.markFailed("b.pdf")

            assertFalse(policy.draft!!.isReadyToPublish)
            assertThrows<IllegalStateException> { policy.publish() }
        }

        @Test
        fun `replacing a file uploads it again and the newest upload wins`() {
            uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"))
            uploadProcessed("addendum.pdf", rule("vacation", "BR", "25 days", "addendum.pdf"))

            policy.addFiles(listOf("handbook.pdf"))
            policy.markProcessed("handbook.pdf", listOf(rule("vacation", "BR", "20 days", "handbook.pdf")))

            val draft = policy.draft!!
            assertEquals(listOf("addendum.pdf", "handbook.pdf"), draft.files.map { it.name })
            assertEquals(listOf("20 days"), draft.rules.active.map { it.text })
            assertEquals(listOf("25 days"), draft.rules.replaced.map { it.text })
        }

        @Test
        fun `replaced file goes back to the queue`() {
            uploadProcessed("handbook.pdf")

            policy.addFiles(listOf("handbook.pdf"))

            assertEquals(FileStatus.QUEUED, policy.draft!!.files.single().status)
        }

        @Test
        fun `removing a file drops its rules`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))
            uploadProcessed("b.pdf", rule("parking", "BR", "free", "b.pdf"))

            policy.removeFile("a.pdf")

            assertEquals(listOf("parking"), policy.draft!!.rules.active.map { it.topic })
        }

        @Test
        fun `removing an unknown file is rejected`() {
            policy.addFiles(listOf("a.pdf"))

            assertThrows<IllegalArgumentException> { policy.removeFile("missing.pdf") }
        }

        @Test
        fun `file operations require a draft`() {
            assertThrows<IllegalStateException> { policy.removeFile("a.pdf") }
            assertThrows<IllegalStateException> { policy.startProcessing("a.pdf", 10) }
            assertThrows<IllegalStateException> { policy.discardDraft() }
        }

        @Test
        fun `discarding the draft removes it`() {
            policy.addFiles(listOf("a.pdf"))

            policy.discardDraft()

            assertNull(policy.draft)
            policy.addFiles(listOf("b.pdf"))
            assertEquals(1, policy.draft!!.number)
        }

        @Test
        fun `new draft starts from the files of the current version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))

            policy.addFiles(listOf("benefits.pdf"))

            val draft = policy.draft!!
            assertEquals(2, draft.number)
            assertEquals(listOf("handbook.pdf", "benefits.pdf"), draft.files.map { it.name })
            assertEquals(FileStatus.PROCESSED, draft.files.first().status)
        }

        @Test
        fun `editing the draft does not change the published version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))

            policy.addFiles(listOf("benefits.pdf"))
            policy.removeFile("handbook.pdf")

            assertEquals(listOf("handbook.pdf"), policy.liveVersion("BR")!!.files.map { it.name })
        }

        @Test
        fun `empty draft cannot be published`() {
            policy.addFiles(listOf("a.pdf"))
            policy.removeFile("a.pdf")

            assertThrows<IllegalStateException> { policy.publish() }
        }
    }

    @Nested
    inner class Changes {
        @Test
        fun `everything is added when nothing is live in the country`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"), rule("vacation", "FR", "25 jours", "a.pdf"))

            val changes = policy.changesAgainstLive("BR")

            assertEquals(listOf("vacation"), changes.added.map { it.topic })
            assertEquals(emptyList(), changes.changed)
            assertEquals(emptyList(), changes.removed)
        }

        @Test
        fun `compares the draft with the version live in that country`() {
            publishVersion(
                rule("vacation", "BR", "30 days", "handbook.pdf"),
                rule("parking", "BR", "free", "handbook.pdf"),
                rule("vacation", "FR", "25 jours", "handbook.pdf"),
            )
            policy.addFiles(listOf("handbook.pdf"))
            policy.markProcessed(
                "handbook.pdf",
                listOf(
                    rule("vacation", "BR", "20 days", "handbook.pdf"),
                    rule("remote work", "BR", "2 days", "handbook.pdf"),
                    rule("vacation", "FR", "25 jours", "handbook.pdf"),
                ),
            )

            val brazil = policy.changesAgainstLive("BR")
            val france = policy.changesAgainstLive("FR")

            assertEquals(listOf("remote work"), brazil.added.map { it.topic })
            assertEquals(listOf("30 days" to "20 days"), brazil.changed.map { it.before.text to it.after.text })
            assertEquals(listOf("parking"), brazil.removed.map { it.topic })
            assertEquals(PolicyChanges(emptyList(), emptyList(), emptyList()), france)
        }

        @Test
        fun `changes require a draft`() {
            assertThrows<IllegalStateException> { policy.changesAgainstLive("BR") }
        }
    }

    @Nested
    inner class Publish {
        @Test
        fun `publishing activates the version now in every country it covers`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), rule("vacation", "US", "15 days", "handbook.pdf"))

            assertNull(policy.draft)
            assertEquals(1, policy.liveVersion("BR")!!.number)
            assertEquals(1, policy.liveVersion("US")!!.number)
            assertNull(policy.liveVersion("FR"))
            assertEquals(VersionStatus.PUBLISHED, policy.liveVersion("BR")!!.status)
            assertFalse(policy.hasPendingRollout())
        }

        @Test
        fun `a scheduled country stays on its previous version until the activation date`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), rule("vacation", "FR", "25 jours", "handbook.pdf"))
            val activation = nextWeek

            publishVersion(
                rule("vacation", "BR", "20 days", "handbook.pdf"),
                rule("vacation", "FR", "20 jours", "handbook.pdf"),
                scheduled = mapOf("FR" to activation),
            )

            assertEquals(2, policy.liveVersion("BR")!!.number)
            assertEquals(1, policy.liveVersion("FR")!!.number)
            assertTrue(policy.hasPendingRollout())

            clock.now = activation

            assertEquals(2, policy.liveVersion("FR")!!.number)
            assertFalse(policy.hasPendingRollout())
        }

        @Test
        fun `activation dates cannot be in the past`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))

            assertThrows<IllegalArgumentException> {
                policy.publish(mapOf("BR" to clock.now.minusSeconds(1)))
            }
        }

        @Test
        fun `activation dates must target countries covered by the version`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))

            assertThrows<IllegalArgumentException> { policy.publish(mapOf("FR" to nextWeek)) }
        }

        @Test
        fun `version without rules cannot be published`() {
            uploadProcessed("a.pdf")

            assertThrows<IllegalArgumentException> { policy.publish() }
        }

        @Test
        fun `publishing requires a draft`() {
            assertThrows<IllegalStateException> { policy.publish() }
        }
    }

    @Nested
    inner class SingleRollout {
        @Test
        fun `new draft cannot be created while an activation is pending`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), scheduled = mapOf("BR" to nextWeek))

            assertThrows<IllegalStateException> { policy.addFiles(listOf("benefits.pdf")) }
        }

        @Test
        fun `files cannot be added to an existing draft while an activation is pending`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            policy.addFiles(listOf("benefits.pdf"))
            policy.restore(1, mapOf("BR" to nextWeek))

            assertThrows<IllegalStateException> { policy.addFiles(listOf("other.pdf")) }
            assertThrows<IllegalStateException> { policy.publish() }
        }

        @Test
        fun `drafts are allowed again once the rollout completes`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), scheduled = mapOf("BR" to nextWeek))

            clock.advance(Duration.ofDays(7))
            policy.addFiles(listOf("benefits.pdf"))

            assertNotNull(policy.draft)
        }
    }

    @Nested
    inner class Restore {
        @Test
        fun `restoring a previous version makes it live again`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))

            policy.restore(1)

            assertEquals(1, policy.liveVersion("BR")!!.number)
        }

        @Test
        fun `restore can be scheduled per country`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), rule("vacation", "US", "15 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"), rule("vacation", "US", "10 days", "handbook.pdf"))
            val activation = nextWeek

            policy.restore(1, mapOf("US" to activation))

            assertEquals(1, policy.liveVersion("BR")!!.number)
            assertEquals(2, policy.liveVersion("US")!!.number)
            clock.now = activation
            assertEquals(1, policy.liveVersion("US")!!.number)
        }

        @Test
        fun `restore cancels pending activations of the current rollout`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), rule("vacation", "FR", "25 jours", "handbook.pdf"))
            publishVersion(
                rule("vacation", "BR", "20 days", "handbook.pdf"),
                rule("vacation", "FR", "20 jours", "handbook.pdf"),
                scheduled = mapOf("FR" to nextWeek),
            )

            policy.restore(1)

            clock.advance(Duration.ofDays(30))
            assertEquals(1, policy.liveVersion("BR")!!.number)
            assertEquals(1, policy.liveVersion("FR")!!.number)
            assertFalse(policy.hasPendingRollout())
        }

        @Test
        fun `invalid restore keeps the pending rollout`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"), scheduled = mapOf("BR" to nextWeek))

            assertThrows<IllegalArgumentException> { policy.restore(1, mapOf("FR" to nextWeek)) }

            assertTrue(policy.hasPendingRollout())
        }

        @Test
        fun `next draft starts from the restored version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            policy.restore(1)

            policy.addFiles(listOf("benefits.pdf"))

            assertEquals(3, policy.draft!!.number)
            assertEquals(listOf("30 days"), policy.draft!!.rules.active.map { it.text })
        }

        @Test
        fun `only published versions can be restored`() {
            policy.addFiles(listOf("a.pdf"))

            assertThrows<IllegalArgumentException> { policy.restore(1) }
            assertThrows<IllegalArgumentException> { policy.restore(99) }
        }

        @Test
        fun `published versions are listed in order`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            policy.addFiles(listOf("draft.pdf"))

            assertEquals(listOf(1, 2), policy.publishedVersions.map { it.number })
        }
    }
}
