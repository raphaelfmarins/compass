package ai.voxa.compass.service

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.AnswerDraft
import ai.voxa.compass.domain.assist.AnswerUnavailableException
import ai.voxa.compass.domain.assist.Reading
import ai.voxa.compass.domain.assist.ReplyAssembly
import ai.voxa.compass.domain.policy.CoverageGap
import ai.voxa.compass.domain.policy.MutableClock
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.Scope
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.ReplyField
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationContext
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistServiceTest {
    private val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
    private val reader = mockk<SituationReader>()
    private val composer = mockk<AnswerComposer>()
    private val embeddings = mockk<Embeddings>()
    private val index = mockk<RuleIndex>()
    private val translator = mockk<Translator>()
    private val service = AssistService(reader, composer, embeddings, index, clock, translator)

    private val vacation = Rule("vacation", Scope("BR"), "30 days", "ferias.md", "2.1")
    private val overtime = Rule("overtime", Scope("BR"), "2 hours a day", "jornada.md", "1")
    private val contact = Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("BR"), "people.br@varanda.example", "ferias.md")
    private val french = Rule("congés", Scope("FR"), "25 jours", "conges.md", "1")
    private val frenchContact = Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("FR"), "rh@varanda.example", "conges.md")

    private val policy = Policy("acme", clock).apply {
        val files = listOf("ferias.md", "jornada.md", "conges.md").map { PolicyFile(UUID.randomUUID(), it, 1, clock.instant()) }
        addFiles(files)
        markProcessed("ferias.md", listOf(vacation, contact))
        markProcessed("jornada.md", listOf(overtime))
        markProcessed("conges.md", listOf(french, frenchContact))
        recordUnsafeLinks("ferias.md", listOf("https://evil.example"))
        publish()
    }

    private val sent = slot<AnswerRequest>()
    private val steps = mutableListOf<AssistStep>()

    init {
        every { reader.read(any(), any(), any()) } returns Reading(title = "Vacation", person = "Marcos", people = listOf("Marcos"))
        every { embeddings.query(any()) } returns FloatArray(1024)
        every { index.rank(any(), any(), any()) } answers { firstArg<Collection<UUID>>().reversed() }
        every { composer.compose(capture(sent)) } returns AnswerDraft(
            route = Route.SELF_SERVICE,
            verdict = "Yes. See https://evil.example/form",
            citedRefs = listOf("R1"),
        )
    }

    private fun request(known: SituationContext = SituationContext(), home: HomeLocation? = HomeLocation("BR-SP"), text: String = "Can Marcos take 3 weeks?") =
        AssistRequest(Language.EN_US, "Ana", home, known, listOf(Turn(Speaker.MANAGER, "Hi"), Turn(Speaker.ASSISTANT, "Hello")), text, RuleSource.Live(policy))

    @Test
    fun `answers from the live rules of the situation's country, ranked, with the HR contact`() {
        val result = service.reply(request()) { steps += it }

        assertEquals(ReplyKind.ANSWER, result.reply.kind)
        assertEquals(listOf(AssistStep.CONTEXT, AssistStep.RETRIEVAL, AssistStep.ROUTE, AssistStep.COMPOSE), steps)
        assertEquals(listOf(overtime, contact, vacation), sent.captured.candidates.map { it.rule }, "rank order")
        assertEquals(SituationContext(person = "Marcos", country = "BR", location = "BR-SP"), result.context)
        assertEquals("Yes. See", result.reply.verdict, "unsafe link removed")
        assertEquals(1, result.reply.trace!!.ruleApplied!!.versionNumber)
        assertEquals(clock.instant(), result.reply.trace!!.ruleApplied!!.effectiveAt)
        assertEquals(3, sent.captured.conversation.size)
        verify { embeddings.query("Hi\nCan Marcos take 3 weeks?") }
    }

    @Test
    fun `retrieval embeds the reading's summary with the manager's words`() {
        every { reader.read(any(), any(), any()) } returns Reading(summary = "Vacation of 3 weeks in December?", person = "Marcos")

        service.reply(request())

        verify { embeddings.query("Vacation of 3 weeks in December?\nHi\nCan Marcos take 3 weeks?") }
    }

    @Test
    fun `the HR contact joins the candidates when ranking leaves it out`() {
        every { index.rank(any(), any(), any()) } returns listOf(vacation.id)

        service.reply(request())

        assertEquals(listOf(vacation, contact), sent.captured.candidates.map { it.rule })
    }

    @Test
    fun `asks where the person works before retrieving anything`() {
        every { reader.read(any(), any(), any()) } returns Reading(elsewhere = true, elsewhereWords = "in another country", person = "Léa")

        val result = service.reply(request(text = "Can Léa, in another country, take 3 weeks?"))

        assertEquals(ReplyKind.CLARIFY, result.reply.kind)
        assertEquals(listOf("BR", "FR"), result.reply.clarify!!.options.map { it.value })
        assertEquals(SituationContext(person = "Léa"), result.context)
        verify(exactly = 0) { composer.compose(any()) }
    }

    @Test
    fun `without embeddings, rules are ranked without similarity`() {
        every { embeddings.query(any()) } throws IllegalStateException("down")

        service.reply(request())

        verify { index.rank(any(), null, any()) }
    }

    @Test
    fun `a country without a live policy gets the nothing-to-answer-from message without calling the model`() {
        val result = service.reply(request(known = SituationContext(country = "US")))

        assertEquals(ReplyAssembly.nothingToAnswerFrom(Language.EN_US), result.reply)
        assertEquals("US", result.context.country)
        verify(exactly = 0) { composer.compose(any()) }
    }

    @Test
    fun `a company without a published policy gets the same message, located at the manager's home`() {
        every { reader.read(any(), any(), any()) } returns Reading(elsewhere = true, elsewhereWords = "in another country", person = "Léa")

        val result = service.reply(request(text = "Can Léa, in another country, take 3 weeks?").copy(rules = RuleSource.Live(Policy("empty", clock))))

        assertTrue(result.reply.notCovered)
        assertEquals("BR", result.context.country, "the coverage gap is counted in Insights by country")
        verify(exactly = 0) { composer.compose(any()) }
    }

    @Test
    fun `a text the model wrote in another language is translated into the manager's, with its original`() {
        val english = "Harassment, discrimination or misconduct reports are HR-led. The manager must escalate within 24 hours (see POL-12)."
        every { composer.compose(any()) } returns AnswerDraft(
            route = Route.HR_ALIGNMENT,
            verdict = "Oriente o colaborador a entregar o atestado e alinhe o afastamento com o RH.",
            why = "O atestado deve ser entregue em até 48 horas.",
            citedRefs = listOf("R1"),
            nextSteps = listOf(english, "Peça o atestado."),
        )
        val withoutIds = "Harassment, discrimination or misconduct reports are HR-led. The manager must escalate within 24 hours."
        every { translator.translate(withoutIds, Language.PT_BR) } returns "Denúncias de assédio são conduzidas pelo RH."

        val reply = service.reply(request().copy(language = Language.PT_BR)).reply

        assertEquals(listOf("Denúncias de assédio são conduzidas pelo RH.", "Peça o atestado."), reply.nextSteps)
        assertEquals(listOf(Original(ReplyField.NEXT_STEP, "en", withoutIds, index = 0)), reply.originals, "internal ids are stripped from the original too")
        assertEquals("Fale com o RH:", reply.hrContact!!.text)
    }

    @Test
    fun `a text that cannot be translated is kept as written`() {
        val english = "Agree the dates with the employee and tell HR before the leave starts."
        every { composer.compose(any()) } returns AnswerDraft(route = Route.SELF_SERVICE, verdict = english, citedRefs = listOf("R1"))
        every { translator.translate(any(), any()) } throws RuntimeException("throttled")

        val reply = service.reply(request().copy(language = Language.FR_FR)).reply

        assertEquals(english, reply.verdict)
        assertTrue(reply.originals.isEmpty())
    }

    @Test
    fun `a model failure is reported as unavailable`() {
        every { composer.compose(any()) } throws RuntimeException("throttled")

        assertThrows<AnswerUnavailableException> { service.reply(request()) }
    }

    @Test
    fun `Admin preview answers from the chosen version`() {
        val draft = policy.allVersions.last()
        val result = service.reply(request(known = SituationContext(country = "FR")).copy(rules = RuleSource.Fixed(draft)))

        assertEquals(setOf(french, frenchContact), sent.captured.candidates.map { it.rule }.toSet())
        assertNull(result.reply.trace!!.ruleApplied!!.effectiveAt)
        assertEquals(setOf("BR", "FR"), RuleSource.Fixed(draft).countries)
        assertNull(RuleSource.Fixed(draft).version("US"))
    }
}
