package ai.voxa.compass.domain.situation

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SituationListTest {
    private fun summary(
        title: String,
        minutesAgo: Long,
        pinned: Boolean = false,
        done: Boolean = false,
        route: Route? = Route.SELF_SERVICE,
        person: String? = null,
    ) = SituationSummary(
        id = UUID.randomUUID(),
        title = title,
        route = route,
        status = if (done) SituationStatus.DONE else SituationStatus.OPEN,
        outcome = null,
        pinned = pinned,
        context = SituationContext(person = person),
        createdAt = T0,
        lastActivityAt = T0.minusSeconds(minutesAgo * 60),
    )

    private val old = summary("Old open", 30)
    private val recent = summary("Recent open", 1, route = Route.HR_ESCALATION)
    private val pinnedDone = summary("Pinned and done", 90, pinned = true, done = true)
    private val done = summary("Done", 0, done = true, route = Route.HR_ALIGNMENT)
    private val unanswered = summary("Clarifying", 5, route = null)
    private val all = listOf(old, recent, pinnedDone, done, unanswered)

    @Test
    fun `groups pinned, open, then done, newest activity first in each`() {
        val page = SituationList.page(all, route = null, cursor = null)

        assertEquals(listOf(pinnedDone, recent, unanswered, old, done), page.items)
        assertEquals(listOf(SituationGroup.PINNED, SituationGroup.OPEN, SituationGroup.OPEN, SituationGroup.OPEN, SituationGroup.DONE), page.items.map { it.group })
        assertNull(page.nextCursor)
        assertEquals(5, page.total)
    }

    @Test
    fun `pages follow the cursor until the end`() {
        val first = SituationList.page(all, null, null, limit = 2)
        val second = SituationList.page(all, null, first.nextCursor, limit = 2)
        val third = SituationList.page(all, null, second.nextCursor, limit = 2)

        assertEquals(listOf(pinnedDone, recent), first.items)
        assertEquals(listOf(unanswered, old), second.items)
        assertEquals(listOf(done), third.items)
        assertNull(third.nextCursor)
    }

    @Test
    fun `filters by route, counts and the total ignore the cursor`() {
        val page = SituationList.page(all, Route.SELF_SERVICE, null)

        assertEquals(listOf(pinnedDone, old), page.items)
        assertEquals(2, page.total)
        assertEquals(RouteCounts(all = 5, selfService = 2, hrAlignment = 1, hrEscalation = 1), page.counts)
    }

    @Test
    fun `rejects bad cursors and limits`() {
        val encoder = Base64.getUrlEncoder()
        listOf("%%%", encoder.encodeToString("1:2".toByteArray()), encoder.encodeToString("9:1:${UUID.randomUUID()}".toByteArray()),
            encoder.encodeToString("1:x:${UUID.randomUUID()}".toByteArray()), encoder.encodeToString("1:1:nope".toByteArray()))
            .forEach { assertThrows<IllegalArgumentException>(it) { SituationList.page(all, null, it) } }
        assertThrows<IllegalArgumentException> { SituationList.page(all, null, null, limit = 21) }
        assertThrows<IllegalArgumentException> { SituationList.page(all, null, null, limit = 0) }
    }

    @Test
    fun `search matches every word in title or person, ignoring case and accents, recent first`() {
        val ferias = summary("Férias em dezembro", 10, person = "Marcos")
        val other = summary("Overtime", 2, person = "Márcia")
        val list = listOf(ferias, other, old)

        assertEquals(listOf(ferias), SituationList.search(list, "FERIAS marcos"))
        assertEquals(listOf(other), SituationList.search(list, "marcia"))
        assertEquals(listOf(other, ferias, old), SituationList.search(list, "  "))
        assertEquals(emptyList(), SituationList.search(list, "nobody"))
    }

    @Test
    fun `search returns at most 20`() {
        val many = (1..30).map { summary("Shift $it", it.toLong()) }

        assertEquals(SituationList.MAX_SEARCH_RESULTS, SituationList.search(many, "shift").size)
    }
}
