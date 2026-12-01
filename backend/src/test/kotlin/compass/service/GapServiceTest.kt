package compass.service

import compass.domain.access.Language
import compass.domain.insights.Category
import compass.domain.insights.GapQuestion
import compass.domain.insights.Outcome
import compass.domain.insights.Situation
import compass.repository.CompanyLock
import compass.repository.GapRepository
import compass.repository.NearestTopic
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.springframework.transaction.support.TransactionCallback
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlin.test.assertEquals

class GapServiceTest {
    private val now = Instant.parse("2026-11-26T12:00:00Z")
    private val namer = mockk<GapTopicNamer>()
    private val advisor = mockk<GapAdvisor>()
    private val embeddings = mockk<Embeddings>()
    private val gaps = mockk<GapRepository>(relaxed = true) { every { hasQuestion(any()) } returns false }
    private val lock = mockk<CompanyLock>(relaxed = true)
    private val transaction = mockk<TransactionTemplate> {
        every { execute(any<TransactionCallback<Any>>()) } answers { firstArg<TransactionCallback<Any>>().doInTransaction(mockk()) }
    }
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val service = GapService(namer, advisor, embeddings, gaps, lock, transaction, clock, Executor(Runnable::run))

    private val situationId = UUID.randomUUID()
    private val situation = Situation("BR", Category.OTHER, Outcome.NOT_KNOWN, "manager-1", now.minusSeconds(60))
    private val questions = listOf("Can [[P1]] take a day off to donate blood?")
    private val vector = floatArrayOf(1f, 0f)

    init {
        every { namer.name(questions, Category.OTHER) } returns "Leave for blood donation."
        every { embeddings.documents(listOf("Leave for blood donation")) } returns listOf(vector)
        every { advisor.advise("Leave for blood donation", Category.OTHER) } returns GapAdvice(
            GapText("Blood donation leave", "No rule.", "Managers ask HR.", "Add a rule."),
            GapText("Licença para doação de sangue", "Sem regra.", "Gestores perguntam ao RH.", "Adicione uma regra."),
            GapText("Congé pour don du sang", "Aucune règle.", "Les managers demandent aux RH.", "Ajoutez une règle."),
        )
    }

    @Test
    fun `a question close enough to a topic joins it, without writing advice again`() {
        val existing = UUID.randomUUID()
        every { gaps.nearestTopic("varanda", vector) } returns NearestTopic(existing, 0.9)

        service.recordLater(situationId, "varanda", situation, questions)

        verify { gaps.record(situationId, "varanda", GapQuestion(existing, "BR", Category.OTHER, "manager-1", situation.createdAt)) }
        verify(exactly = 0) { advisor.advise(any(), any()) }
        verify(exactly = 0) { gaps.createTopic(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `otherwise a new topic is created with its advice, written once`() {
        every { gaps.nearestTopic("varanda", vector) } returns NearestTopic(UUID.randomUUID(), 0.8)
        val id = slot<UUID>()
        val texts = slot<Map<Language, GapText>>()

        service.recordLater(situationId, "varanda", situation, questions)

        verify { lock.acquire("gap-topics", "varanda") }
        verify { gaps.createTopic("varanda", capture(id), capture(texts), vector, now) }
        assertEquals(
            mapOf(
                Language.EN_US to GapText("Leave for blood donation", "No rule.", "Managers ask HR.", "Add a rule."),
                Language.PT_BR to GapText("Licença para doação de sangue", "Sem regra.", "Gestores perguntam ao RH.", "Adicione uma regra."),
                Language.FR_FR to GapText("Congé pour don du sang", "Aucune règle.", "Les managers demandent aux RH.", "Ajoutez une règle."),
            ),
            texts.captured,
            "every UI language, with the English title that was embedded",
        )
        verify { gaps.record(situationId, "varanda", GapQuestion(id.captured, "BR", Category.OTHER, "manager-1", situation.createdAt)) }
    }

    @Test
    fun `the first topic of a company is new`() {
        every { gaps.nearestTopic("varanda", vector) } returns null

        service.recordLater(situationId, "varanda", situation, questions)

        verify { gaps.createTopic("varanda", any(), any(), vector, now) }
    }

    @Test
    fun `a translation left out, empty or untidy is stored cleaned or not at all, so it shows in English`() {
        every { gaps.nearestTopic("varanda", vector) } returns null
        every { advisor.advise(any(), any()) } returns GapAdvice(
            GapText("Blood donation leave", "No rule.", "Managers ask HR.", "Add a rule."),
            ptBr = GapText("\"Licença para doação de sangue.\"", "Sem regra.", "Gestores perguntam ao RH.", "Adicione uma regra."),
            frFr = GapText("", "", "", ""),
        )
        val texts = slot<Map<Language, GapText>>()

        service.recordLater(situationId, "varanda", situation, questions)

        verify { gaps.createTopic("varanda", any(), capture(texts), vector, now) }
        assertEquals(setOf(Language.EN_US, Language.PT_BR), texts.captured.keys)
        assertEquals("Licença para doação de sangue", texts.captured.getValue(Language.PT_BR).title)
    }

    @Test
    fun `incomplete English texts are a failure`() {
        every { gaps.nearestTopic("varanda", vector) } returns null
        every { advisor.advise(any(), any()) } returns GapAdvice(GapText("Blood donation leave", "", "", ""))

        service.recordLater(situationId, "varanda", situation, questions)

        verify(exactly = 0) { gaps.createTopic(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { gaps.record(any(), any(), any()) }
    }

    @Test
    fun `a similar topic created meanwhile is joined instead of creating another one`() {
        val meanwhile = UUID.randomUUID()
        every { gaps.nearestTopic("varanda", vector) } returnsMany listOf(null, NearestTopic(meanwhile, 1.0))

        service.recordLater(situationId, "varanda", situation, questions)

        verify(exactly = 0) { gaps.createTopic(any(), any(), any(), any(), any()) }
        verify { gaps.record(situationId, "varanda", GapQuestion(meanwhile, "BR", Category.OTHER, "manager-1", situation.createdAt)) }
    }

    @Test
    fun `a situation is recorded once, so later not-covered turns cost nothing`() {
        every { gaps.hasQuestion(situationId) } returns true

        service.recordLater(situationId, "varanda", situation, questions)

        verify(exactly = 0) { namer.name(any(), any()) }
        verify(exactly = 0) { gaps.record(any(), any(), any()) }
    }

    @Test
    fun `an executor that refuses the task never fails the reply`() {
        val refusing = GapService(namer, advisor, embeddings, gaps, lock, transaction, clock) { throw RejectedExecutionException("shutting down") }

        assertDoesNotThrow { refusing.recordLater(situationId, "varanda", situation, questions) }
    }

    @Test
    fun `forgetting a situation deletes its gap`() {
        service.forget(situationId)

        verify { gaps.delete(situationId) }
    }

    @Test
    fun `a failure never reaches the manager's reply and records nothing`() {
        every { namer.name(any(), any()) } throws IllegalStateException("Bedrock is down")

        assertDoesNotThrow { service.recordLater(situationId, "varanda", situation, questions) }

        verify(exactly = 0) { gaps.record(any(), any(), any()) }
    }

    @Test
    fun `an empty topic is a failure`() {
        every { namer.name(any(), any()) } returns "  "

        service.recordLater(situationId, "varanda", situation, questions)

        verify(exactly = 0) { gaps.record(any(), any(), any()) }
    }
}
