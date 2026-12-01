package compass.domain.policy

import compass.domain.StateConflict
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PolicyTest {
    private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
    private val policy = Policy("acme", clock)

    private val nextWeek get() = clock.now.plus(Duration.ofDays(7))

    /** These tests cover versions and rollouts; the HR contact gap is closed at publish (see PolicyGuardTest). */
    private val CONTACT = GapFix.SetHere("#people-care")

    private fun rule(topic: String, country: String, text: String, file: String, contractType: String? = null) =
        Rule(topic, Scope(country, contractType), text, file)

    private fun uploadProcessed(name: String, vararg rules: Rule) {
        policy.addFiles(files(name))
        policy.markProcessed(name, rules.toList())
    }

    private fun publishVersion(vararg rules: Rule, scheduled: Map<String, Instant> = emptyMap()) {
        uploadProcessed("handbook.pdf", *rules)
        policy.publish(scheduled, gapFix = CONTACT)
    }

    /** A draft alongside a pending activation, as rollouts stored before restore became a draft can leave it. */
    private fun draftWithPendingRollout(): Policy {
        publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
        policy.addFiles(files("benefits.pdf"))
        return Policy.rehydrate("acme", clock, policy.allVersions, policy.activations + Activation("BR", 1, nextWeek), 1)
    }

    @Nested
    inner class Draft {
        @Test
        fun `adding files creates a draft when none exists`() {
            assertNull(policy.draft)

            policy.addFiles(files("handbook.pdf", "benefits.pdf"))

            val draft = assertNotNull(policy.draft)
            assertEquals(1, draft.number)
            assertEquals(listOf("handbook.pdf", "benefits.pdf"), draft.files.map { it.name })
            assertTrue(draft.files.all { it.status == FileStatus.QUEUED })
        }

        @Test
        fun `adding more files reuses the existing draft`() {
            policy.addFiles(files("handbook.pdf"))
            val draft = policy.draft

            policy.addFiles(files("benefits.pdf"))

            assertEquals(draft, policy.draft)
            assertEquals(listOf("handbook.pdf", "benefits.pdf"), policy.draft!!.files.map { it.name })
        }

        @Test
        fun `adding no files is rejected`() {
            assertThrows<IllegalArgumentException> { policy.addFiles(emptyList()) }
        }

        @Test
        fun `all rules are every version's file and own rules, each once`() {
            val vacation = rule("vacation", "BR", "30 days", "handbook.pdf")
            publishVersion(vacation)
            val overtime = rule("overtime", "BR", "2 hours", "extra.pdf")
            uploadProcessed("extra.pdf", overtime)

            val all = policy.allRules()

            assertEquals(listOf(vacation.id, overtime.id), all.filter { it.origin == RuleOrigin.FILE }.map { it.id })
            assertEquals(listOf("#people-care"), all.filter { it.origin == RuleOrigin.ADMIN }.map { it.text })
        }

        @Test
        fun `draft progress is the average of its files`() {
            policy.addFiles(files("a.pdf", "b.pdf", "c.pdf"))
            policy.startProcessing("a.pdf", 50)
            policy.markProcessed("b.pdf", emptyList())

            assertEquals(50, policy.draft!!.progress)
        }

        @Test
        fun `publishing requires every file to be processed`() {
            policy.addFiles(files("a.pdf", "b.pdf"))
            policy.markProcessed("a.pdf", listOf(rule("vacation", "BR", "30 days", "a.pdf")))
            policy.markFailed("b.pdf", FailureReason.UNREADABLE)

            assertFalse(policy.draft!!.isReadyToPublish)
            assertThrows<IllegalStateException> { policy.publish() }
        }

        @Test
        fun `replacing a file uploads it again and the newest upload wins`() {
            uploadProcessed("handbook.pdf", rule("vacation", "BR", "30 days", "handbook.pdf"))
            uploadProcessed("addendum.pdf", rule("vacation", "BR", "25 days", "addendum.pdf"))

            policy.addFiles(files("handbook.pdf"))
            policy.markProcessed("handbook.pdf", listOf(rule("vacation", "BR", "20 days", "handbook.pdf")))

            val draft = policy.draft!!
            assertEquals(listOf("addendum.pdf", "handbook.pdf"), draft.files.map { it.name })
            assertEquals(listOf("20 days"), draft.rules.active.map { it.text })
            assertEquals(listOf("25 days"), draft.rules.replaced.map { it.text })
        }

        @Test
        fun `replaced file goes back to the queue`() {
            uploadProcessed("handbook.pdf")

            policy.addFiles(files("handbook.pdf"))

            assertEquals(FileStatus.QUEUED, policy.draft!!.files.single().status)
        }

        @Test
        fun `removing a file drops its rules`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))
            uploadProcessed("b.pdf", rule("parking", "BR", "free", "b.pdf"))

            policy.removeFile("a.pdf")

            assertEquals(listOf("parking"), policy.draft!!.rules.active.map { it.subject })
        }

        @Test
        fun `rules read before a change follow every later change of the draft`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))
            val draft = policy.draft!!
            assertEquals(listOf("vacation"), draft.rules.active.map { it.subject })

            uploadProcessed("b.pdf", rule("parking", "BR", "free", "b.pdf"))
            assertEquals(listOf("vacation", "parking"), draft.rules.active.map { it.subject })

            policy.removeFile("a.pdf")
            assertEquals(listOf("parking"), draft.rules.active.map { it.subject })

            policy.publish(gapFix = CONTACT)
            assertEquals(listOf("parking", CoverageGap.HR_CONTACT_SUBJECT), draft.rules.active.map { it.subject })
        }

        @Test
        fun `removing an unknown file is rejected`() {
            policy.addFiles(files("a.pdf"))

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
            policy.addFiles(files("a.pdf"))

            policy.discardDraft()

            assertNull(policy.draft)
            policy.addFiles(files("b.pdf"))
            assertEquals(1, policy.draft!!.number)
        }

        @Test
        fun `new draft starts from the files of the current version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))

            policy.addFiles(files("benefits.pdf"))

            val draft = policy.draft!!
            assertEquals(2, draft.number)
            assertEquals(listOf("handbook.pdf", "benefits.pdf"), draft.files.map { it.name })
            assertEquals(FileStatus.PROCESSED, draft.files.first().status)
        }

        @Test
        fun `editing the draft does not change the published version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))

            policy.addFiles(files("benefits.pdf"))
            policy.removeFile("handbook.pdf")

            assertEquals(listOf("handbook.pdf"), policy.liveVersion("BR")!!.files.map { it.name })
        }

        @Test
        fun `empty draft cannot be published`() {
            policy.addFiles(files("a.pdf"))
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

            assertEquals(listOf("vacation"), changes.added.map { it.subject })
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
            policy.addFiles(files("handbook.pdf"))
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

            assertEquals(listOf("remote work"), brazil.added.map { it.subject })
            assertEquals(listOf("30 days" to "20 days"), brazil.changed.map { it.before.text to it.after.text })
            assertEquals(listOf("parking"), brazil.removed.map { it.subject })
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
                policy.publish(mapOf("BR" to clock.now.minusSeconds(1)), gapFix = CONTACT)
            }
        }

        @Test
        fun `activation dates must target countries covered by the version`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))

            assertThrows<IllegalArgumentException> { policy.publish(mapOf("FR" to nextWeek), gapFix = CONTACT) }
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

            assertThrows<IllegalStateException> { policy.addFiles(files("benefits.pdf")) }
        }

        @Test
        fun `files cannot be added to an existing draft while an activation is pending`() {
            val policy = draftWithPendingRollout()

            assertThrows<IllegalStateException> { policy.addFiles(files("other.pdf")) }
            assertThrows<IllegalStateException> { policy.publish() }
        }

        @Test
        fun `drafts are allowed again once the rollout completes`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), scheduled = mapOf("BR" to nextWeek))

            clock.advance(Duration.ofDays(7))
            policy.addFiles(files("benefits.pdf"))

            assertNotNull(policy.draft)
        }
    }

    @Nested
    inner class Restore {
        @Test
        fun `restoring starts a draft with the version's files and own rules, keeping their ids`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            val first = policy.publishedVersions.first()

            val draft = policy.restore(1)

            assertEquals(draft, policy.draft)
            assertEquals(3, draft.number)
            assertEquals(first.files.map { it.id }, draft.files.map { it.id })
            assertEquals(first.versionRules.map { it.id }, draft.versionRules.map { it.id })
            assertEquals(first.rules.active.map { it.id }, draft.rules.active.map { it.id })
        }

        @Test
        fun `nothing goes live until the restored draft is published`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))

            policy.restore(1)

            assertEquals(2, policy.liveVersion("BR")!!.number)
            assertEquals(listOf("30 days"), policy.changesAgainstLive("BR").changed.map { it.after.text })
        }

        @Test
        fun `publishing the restored draft makes the former live version previous`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            policy.restore(1)

            policy.publish()

            assertEquals(3, policy.liveVersion("BR")!!.number)
            assertEquals(
                listOf(VersionState.PREVIOUS, VersionState.PREVIOUS, VersionState.LIVE),
                policy.allVersions.map(policy::stateOf),
            )
        }

        @Test
        fun `next draft starts from the published restored version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            policy.restore(1)
            policy.publish()

            policy.addFiles(files("benefits.pdf"))

            assertEquals(4, policy.draft!!.number)
            assertEquals(listOf("30 days"), policy.draft!!.rules.active.filter { it.origin == RuleOrigin.FILE }.map { it.text })
        }

        @Test
        fun `restoring replaces the current draft`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            uploadProcessed("benefits.pdf", rule("benefits", "BR", "meal card", "benefits.pdf"))

            val replaced = policy.draft!!.id

            policy.restore(1, replacing = replaced)

            assertEquals(3, policy.draft!!.number)
            assertEquals(policy.publishedVersions.first().files.map { it.id }, policy.draft!!.files.map { it.id })
            assertEquals(3, policy.allVersions.size)
        }

        @Test
        fun `restoring keeps a draft other than the one the Admin saw`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            policy.addFiles(files("benefits.pdf"))
            val draft = policy.draft

            val conflict = assertThrows<StateConflict> { policy.restore(1) }

            assertEquals(StateConflict.Code.DRAFT_CHANGED, conflict.code)
            assertEquals(draft, policy.draft)
            assertEquals(StateConflict.Code.DRAFT_CHANGED, assertThrows<StateConflict> { policy.restore(1, replacing = UUID.randomUUID()) }.code)
        }

        @Test
        fun `restoring expecting a draft that is gone is refused`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))

            val conflict = assertThrows<StateConflict> { policy.restore(1, replacing = UUID.randomUUID()) }

            assertEquals(StateConflict.Code.DRAFT_CHANGED, conflict.code)
            assertNull(policy.draft)
        }

        @Test
        fun `a version live in any country cannot be restored`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))

            assertThrows<IllegalArgumentException> { policy.restore(1) }
            assertNull(policy.draft)
        }

        @Test
        fun `only published versions can be restored`() {
            policy.addFiles(files("a.pdf"))

            assertThrows<IllegalArgumentException> { policy.restore(1) }
            assertThrows<IllegalArgumentException> { policy.restore(99) }
        }

        @Test
        fun `restoring is refused while a rollout is pending`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "10 days", "handbook.pdf"), scheduled = mapOf("BR" to nextWeek))

            val conflict = assertThrows<StateConflict> { policy.restore(1) }

            assertEquals(StateConflict.Code.ROLLOUT_IN_PROGRESS, conflict.code)
            assertNull(policy.draft)
        }

        @Test
        fun `published versions are listed in order`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))
            policy.addFiles(files("draft.pdf"))

            assertEquals(listOf(1, 2), policy.publishedVersions.map { it.number })
        }
    }

    @Nested
    inner class ReplaceFile {
        @Test
        fun `replacing a file swaps it for the new upload at the end`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))
            uploadProcessed("b.pdf")
            val replacement = file("a-v2.pdf")

            policy.replaceFile("a.pdf", replacement)

            assertEquals(listOf("b.pdf", "a-v2.pdf"), policy.draft!!.files.map { it.name })
            assertEquals(replacement, policy.draft!!.file(replacement.id))
        }

        @Test
        fun `replacing is blocked while a rollout is pending`() {
            val policy = draftWithPendingRollout()

            assertThrows<IllegalStateException> { policy.replaceFile("benefits.pdf", file("benefits-v2.pdf")) }
        }

        @Test
        fun `replacing an unknown file is rejected`() {
            policy.addFiles(files("a.pdf"))

            assertThrows<IllegalArgumentException> { policy.replaceFile("missing.pdf", file("b.pdf")) }
        }

        @Test
        fun `failed file keeps its failure reason until it is processed again`() {
            policy.addFiles(files("a.pdf"))
            policy.markFailed("a.pdf", FailureReason.NO_TEXT)

            assertEquals(FailureReason.NO_TEXT, policy.draft!!.files.single().failureReason)
            policy.startProcessing("a.pdf", 10)
            assertNull(policy.draft!!.files.single().failureReason)
        }
    }

    @Nested
    inner class Timeline {
        @Test
        fun `draft is shown as draft with unpublished countries`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))
            val draft = policy.draft!!

            assertEquals(VersionState.DRAFT, policy.stateOf(draft))
            assertEquals(listOf(CountryRollout("BR", CountryState.NOT_PUBLISHED)), policy.rolloutOf(draft))
            assertEquals(draft, policy.version(draft.id))
            assertEquals(clock.now, draft.createdAt)
        }

        @Test
        fun `versions are live, rolling out or previous depending on their countries`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), rule("vacation", "FR", "25 jours", "handbook.pdf"))
            publishVersion(
                rule("vacation", "BR", "20 days", "handbook.pdf"),
                rule("vacation", "FR", "20 jours", "handbook.pdf"),
                scheduled = mapOf("FR" to nextWeek),
            )
            val (first, second) = policy.allVersions

            assertEquals(VersionState.LIVE, policy.stateOf(first))
            assertEquals(
                listOf(CountryRollout("BR", CountryState.SUPERSEDED), CountryRollout("FR", CountryState.LIVE, clock.now)),
                policy.rolloutOf(first),
            )
            assertEquals(VersionState.ROLLING_OUT, policy.stateOf(second))
            assertEquals(
                listOf(CountryRollout("BR", CountryState.LIVE, clock.now), CountryRollout("FR", CountryState.SCHEDULED, nextWeek)),
                policy.rolloutOf(second),
            )

            clock.now = nextWeek

            assertEquals(VersionState.PREVIOUS, policy.stateOf(first))
            assertEquals(VersionState.LIVE, policy.stateOf(second))
        }

        @Test
        fun `publishing records when and by whom`() {
            uploadProcessed("a.pdf", rule("vacation", "BR", "30 days", "a.pdf"))

            policy.publish(publishedBy = "Helena Costa", gapFix = CONTACT)

            val version = policy.publishedVersions.single()
            assertEquals(clock.now, version.publishedAt)
            assertEquals("Helena Costa", version.publishedBy)
        }

        @Test
        fun `a rolling-out version is compared with the version live in each country`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"), rule("vacation", "FR", "25 jours", "handbook.pdf"))
            publishVersion(
                rule("vacation", "BR", "20 days", "handbook.pdf"),
                rule("vacation", "FR", "20 jours", "handbook.pdf"),
                scheduled = mapOf("FR" to nextWeek),
            )
            val rollingOut = policy.allVersions.last()

            assertEquals(PolicyChanges(emptyList(), emptyList(), emptyList()), policy.changesAgainstLive("BR", rollingOut))
            assertEquals(listOf("20 jours"), policy.changesAgainstLive("FR", rollingOut).changed.map { it.after.text })
        }

        @Test
        fun `rehydrated policy keeps versions, activations and the current version`() {
            publishVersion(rule("vacation", "BR", "30 days", "handbook.pdf"))
            publishVersion(rule("vacation", "BR", "20 days", "handbook.pdf"))

            val stored = Policy.rehydrate(
                "acme", clock, policy.allVersions, policy.activations, policy.currentVersionNumber,
            )

            assertEquals(2, stored.currentVersionNumber)
            assertEquals(2, stored.liveVersion("BR")!!.number)
            stored.addFiles(files("benefits.pdf"))
            assertEquals(listOf("20 days"), stored.draft!!.rules.active.filter { it.origin == RuleOrigin.FILE }.map { it.text })
        }
    }
}
