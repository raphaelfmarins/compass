package ai.voxa.compass.domain.policy

import ai.voxa.compass.domain.StateConflict
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Publishing in two steps: the request (validated at once) and its completion once every rule is indexed. */
class PolicyPublishTest {
    private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
    private val policy = Policy("acme", clock)
    private val contact = GapFix.SetHere("#people-care")

    private fun draftWith(name: String, vararg rules: Rule) {
        policy.addFiles(files(name))
        policy.markProcessed(name, rules.toList())
    }

    private val vacation = Rule("vacation", Scope("BR"), "30 days", "handbook.pdf")

    private fun conflict(block: () -> Unit) = assertThrows<StateConflict>(block).code

    @Test
    fun `a request keeps the draft a draft, with its dates, publisher and no progress yet`() {
        draftWith("handbook.pdf", vacation)
        val nextWeek = clock.now.plus(Duration.ofDays(7))

        val draft = policy.requestPublish(mapOf("BR" to nextWeek), "Helena", contact)

        assertEquals(VersionStatus.DRAFT, draft.status)
        assertEquals(PublishRequest(clock.now, "Helena", mapOf("BR" to nextWeek)), draft.publishRequest)
        assertNull(policy.liveVersion("BR"))
    }

    @Test
    fun `the gap fix is applied at the request, so its rule is indexed with the others`() {
        draftWith("handbook.pdf", vacation)

        val draft = policy.requestPublish(emptyMap(), null, contact)

        assertEquals(listOf("#people-care"), draft.versionRules.map { it.text })
    }

    @Test
    fun `a request is checked like a publish`() {
        policy.addFiles(files("handbook.pdf"))

        assertEquals(StateConflict.Code.FILES_NOT_PROCESSED, conflict { policy.requestPublish(emptyMap(), null, contact) })
        assertNull(policy.draft!!.publishRequest)
    }

    @Test
    fun `a second request while publishing conflicts`() {
        draftWith("handbook.pdf", vacation)
        policy.requestPublish(emptyMap(), null, contact)

        assertEquals(StateConflict.Code.PUBLISH_IN_PROGRESS, conflict { policy.requestPublish(emptyMap(), null, contact) })
    }

    @Test
    fun `the draft and the rollout cannot change while publishing`() {
        draftWith("handbook.pdf", vacation)
        policy.publish(gapFix = contact)
        draftWith("extra.pdf", vacation.copy(text = "25 days", sourceFile = "extra.pdf"))
        policy.requestPublish(emptyMap(), null)

        listOf(
            { policy.addFiles(files("more.pdf")) },
            { policy.replaceFile("extra.pdf", file("extra.pdf")) },
            { policy.removeFile("extra.pdf") },
            { policy.discardDraft() },
            { policy.restore(1) },
        ).forEach { assertEquals(StateConflict.Code.PUBLISH_IN_PROGRESS, conflict(it)) }
    }

    @Test
    fun `progress is reported on the request`() {
        draftWith("handbook.pdf", vacation)
        policy.requestPublish(emptyMap(), null, contact)

        policy.reportPublishProgress(60)

        assertEquals(60, policy.draft!!.publishRequest!!.progress)
    }

    @Test
    fun `completing rolls the draft out with the requested dates and publisher`() {
        draftWith("handbook.pdf", vacation)
        val nextWeek = clock.now.plus(Duration.ofDays(7))
        val draft = policy.requestPublish(mapOf("BR" to nextWeek), "Helena", contact)
        clock.advance(Duration.ofMinutes(5))

        policy.completePublish()

        assertNull(policy.draft)
        assertEquals(VersionStatus.PUBLISHED, draft.status)
        assertEquals("Helena", draft.publishedBy)
        assertEquals(clock.now, draft.publishedAt)
        assertNull(draft.publishRequest)
        assertEquals(listOf(Activation("BR", draft.number, nextWeek)), policy.activations)
    }

    @Test
    fun `a date that passed while indexing activates at completion`() {
        draftWith("handbook.pdf", vacation)
        val soon = clock.now.plus(Duration.ofMinutes(1))
        val draft = policy.requestPublish(mapOf("BR" to soon), null, contact)
        clock.advance(Duration.ofMinutes(10))

        policy.completePublish()

        assertEquals(draft, policy.liveVersion("BR"))
        assertEquals(clock.now, policy.activations.single().activatesAt)
    }

    @Test
    fun `completing without a request fails`() {
        draftWith("handbook.pdf", vacation)

        assertThrows<IllegalStateException> { policy.completePublish() }
    }

    @Test
    fun `cancelling clears the request and keeps the applied gap fix`() {
        draftWith("handbook.pdf", vacation)
        policy.requestPublish(emptyMap(), null, contact)

        policy.cancelPublish()

        val draft = assertNotNull(policy.draft)
        assertNull(draft.publishRequest)
        assertEquals(1, draft.versionRules.size)
        policy.requestPublish(emptyMap(), null)
        assertTrue(draft.isPublishing)
    }

    @Test
    fun `rules stored on a file still being indexed count only once it is processed`() {
        policy.addFiles(files("handbook.pdf"))

        policy.storeRulesToIndex("handbook.pdf", listOf(vacation))

        val draft = policy.draft!!
        assertEquals(FileStatus.PROCESSING, draft.files.single().status)
        assertEquals(99, draft.files.single().progress)
        assertEquals(listOf(vacation), draft.files.single().rules)
        assertEquals(emptyList(), draft.rules.active)

        policy.markIndexed("handbook.pdf")

        assertEquals(FileStatus.PROCESSED, draft.files.single().status)
        assertEquals(100, draft.files.single().progress)
        assertEquals(listOf(vacation.id), draft.rules.active.map { it.id })
    }
}
