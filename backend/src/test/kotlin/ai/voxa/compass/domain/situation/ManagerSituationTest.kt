package ai.voxa.compass.domain.situation

import ai.voxa.compass.domain.insights.Category
import ai.voxa.compass.domain.insights.Outcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ManagerSituationTest {
    @Test
    fun `a new situation is open, unpinned and has no route until answered`() {
        val situation = situation()

        assertEquals(SituationStatus.OPEN, situation.status)
        assertFalse(situation.pinned)
        assertNull(situation.route)
        assertFalse(situation.answered)
        assertNull(situation.insightsOutcome)
    }

    @Test
    fun `the title of a new situation is trimmed and capped`() {
        assertEquals(ManagerSituation.MAX_TITLE_LENGTH, situation("x".repeat(500)).title.length)
        assertEquals("Situation", situation("   ").title)
    }

    @Test
    fun `the route is the latest answer's, a clarifying question does not change it`() {
        val situation = situation()
        situation.exchange(clarifying())
        assertNull(situation.route)

        situation.exchange(answer(Route.HR_ALIGNMENT))
        situation.exchange(clarifying())

        assertEquals(Route.HR_ALIGNMENT, situation.route)
        assertEquals(6, situation.messages.size)
    }

    @Test
    fun `an exchange updates context, category and last activity`() {
        val situation = situation()
        val later = T0.plus(Duration.ofHours(2))

        situation.exchange(answer(), later, SituationUpdate(SituationContext(person = "Marcos", country = "BR"), Category.TIME_OFF))

        assertEquals(SituationContext(person = "Marcos", country = "BR"), situation.context)
        assertEquals(Category.TIME_OFF, situation.category)
        assertEquals(later, situation.lastActivityAt)
    }

    @Test
    fun `small talk keeps the route, status, context and category`() {
        val situation = situation()
        situation.exchange(answer(Route.HR_ALIGNMENT), update = SituationUpdate(SituationContext(person = "Marcos", country = "BR"), Category.TIME_OFF))
        situation.markDone(SituationOutcome.ALIGNED_WITH_HR, T0)
        val later = T0.plus(Duration.ofHours(1))

        situation.exchange(Reply.smallTalk(SmallTalk.ACKNOWLEDGEMENT), later, SituationUpdate(SituationContext(person = "Ana", country = "FR"), Category.OTHER))

        assertEquals(Route.HR_ALIGNMENT, situation.route)
        assertEquals(SituationStatus.DONE, situation.status)
        assertEquals(SituationOutcome.ALIGNED_WITH_HR, situation.outcome)
        assertEquals(SituationContext(person = "Marcos", country = "BR"), situation.context)
        assertEquals(Category.TIME_OFF, situation.category)
        assertEquals(later, situation.lastActivityAt)
        assertEquals(4, situation.messages.size)
    }

    @Test
    fun `a situation that began with small talk takes the title of its first real exchange, and keeps it`() {
        val situation = situation("Oi")
        situation.exchange(Reply.smallTalk(SmallTalk.INTRODUCTION), update = SituationUpdate(title = "Saudação"))
        assertEquals("Oi", situation.title)

        situation.exchange(answer(), update = SituationUpdate(title = "Vacation in December"))
        situation.exchange(answer(), update = SituationUpdate(title = "Twenty days"))

        assertEquals("Vacation in December", situation.title)
    }

    @Test
    fun `rename keeps a trimmed title and rejects empty or long ones`() {
        val situation = situation()
        situation.rename("  Marcos vacation ")
        assertEquals("Marcos vacation", situation.title)

        assertThrows<IllegalArgumentException> { situation.rename(" ") }
        assertThrows<IllegalArgumentException> { situation.rename("x".repeat(ManagerSituation.MAX_TITLE_LENGTH + 1)) }
    }

    @Test
    fun `pin and unpin`() {
        val situation = situation()
        situation.pin(true)
        assertTrue(situation.pinned)
        situation.pin(false)
        assertFalse(situation.pinned)
    }

    @Test
    fun `mark as done records the outcome, reopen clears it`() {
        val situation = situation()
        val later = T0.plusSeconds(60)

        situation.markDone(SituationOutcome.HANDLED_MYSELF, later)
        assertEquals(SituationStatus.DONE, situation.status)
        assertEquals(SituationOutcome.HANDLED_MYSELF, situation.outcome)
        assertEquals(later, situation.lastActivityAt)
        assertThrows<IllegalStateException> { situation.markDone(SituationOutcome.NO_OUTCOME, later) }

        situation.reopen(later)
        assertEquals(SituationStatus.OPEN, situation.status)
        assertNull(situation.outcome)
        assertThrows<IllegalStateException> { situation.reopen(later) }
    }

    @Test
    fun `a new message reopens a done situation`() {
        val situation = situation()
        situation.markDone(SituationOutcome.NO_OUTCOME, T0)

        situation.exchange(answer())

        assertEquals(SituationStatus.OPEN, situation.status)
        assertNull(situation.outcome)
    }

    @Test
    fun `Insights outcome comes from the manager's outcome, else from the route`() {
        fun outcomeOf(reply: Reply, outcome: SituationOutcome? = null) = situation().apply {
            exchange(reply)
            outcome?.let { markDone(it, T0) }
        }.insightsOutcome

        assertEquals(Outcome.SOLVED_BY_MANAGER, outcomeOf(answer(Route.SELF_SERVICE)))
        assertEquals(Outcome.BROUGHT_TO_HR, outcomeOf(answer(Route.HR_ALIGNMENT)))
        assertEquals(Outcome.BROUGHT_TO_HR, outcomeOf(answer(Route.HR_ESCALATION)))
        assertEquals(Outcome.NOT_KNOWN, outcomeOf(answer(Route.HR_ESCALATION, notCovered = true)))
        assertEquals(Outcome.SOLVED_BY_MANAGER, outcomeOf(answer(Route.HR_ALIGNMENT), SituationOutcome.HANDLED_MYSELF))
        assertEquals(Outcome.BROUGHT_TO_HR, outcomeOf(answer(Route.SELF_SERVICE), SituationOutcome.ALIGNED_WITH_HR))
        assertEquals(Outcome.BROUGHT_TO_HR, outcomeOf(answer(Route.SELF_SERVICE), SituationOutcome.HR_TOOK_OVER))
        assertEquals(Outcome.SOLVED_BY_MANAGER, outcomeOf(answer(Route.SELF_SERVICE), SituationOutcome.NO_OUTCOME))
    }

    @Test
    fun `rates and reports a reply, not a manager message`() {
        val situation = situation()
        val reply = situation.exchange(answer())

        situation.rate(reply.id, Rating.GOOD)
        situation.report(reply.id)

        val rated = situation.messages.last() as AssistantMessage
        assertEquals(Rating.GOOD, rated.rating)
        assertTrue(rated.reported)
        assertThrows<IllegalArgumentException> { situation.rate(situation.messages.first().id, Rating.BAD) }
        assertThrows<IllegalArgumentException> { situation.report(UUID.randomUUID()) }
    }

    @Test
    fun `an answer needs a route and a verdict, a clarifying reply its question`() {
        assertThrows<IllegalArgumentException> { Reply(ReplyKind.ANSWER, verdict = "x") }
        assertThrows<IllegalArgumentException> { Reply(ReplyKind.ANSWER, route = Route.SELF_SERVICE) }
        assertThrows<IllegalArgumentException> { Reply(ReplyKind.CLARIFY) }
        assertThrows<IllegalArgumentException> { Reply(ReplyKind.SMALL_TALK) }
    }

    @Test
    fun `newer context values win and a new country drops a location elsewhere`() {
        val known = SituationContext(person = "Marcos", country = "BR", location = "BR-SP", contractType = "CLT")

        assertEquals(known.copy(contractType = "Apprentice"), known.updatedWith(SituationContext(contractType = "Apprentice")))
        assertEquals(known.copy(country = "FR", location = null), known.updatedWith(SituationContext(country = "FR")))
        assertEquals(known, known.updatedWith(SituationContext(country = "BR")))
    }
}
