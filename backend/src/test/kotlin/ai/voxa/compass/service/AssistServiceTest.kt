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
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.SmallTalk
import ai.voxa.compass.domain.situation.ReplyField
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationContext
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.slf4j.LoggerFactory
import java.time.Duration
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
    private val service = AssistService(reader, composer, embeddings, index, clock, ReplyTranslator(translator, 2, Duration.ofSeconds(5)))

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
    fun `small talk is acknowledged without retrieval, answer or translation, keeping what was known`() {
        every { reader.read(any(), any(), any()) } returns Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT, person = "Marcos", country = "FR")
        val known = SituationContext(person = "Juliana", country = "BR", location = "BR-SP")

        val result = service.reply(request(known = known, text = "Obrigado")) { steps += it }

        assertEquals(Reply.smallTalk(SmallTalk.ACKNOWLEDGEMENT), result.reply)
        assertEquals(known, result.context)
        assertEquals(listOf(AssistStep.CONTEXT), steps)
        verify(exactly = 0) { embeddings.query(any()) }
        verify(exactly = 0) { composer.compose(any()) }
        verify(exactly = 0) { translator.translate(any(), any()) }
    }

    @Test
    fun `a contract or location set by hand is answered, whatever the reading says`() {
        every { reader.read(any(), any(), any()) } returns Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT)

        val result = service.reply(request(text = "CLT · São Paulo, Brasil").copy(override = SituationContext(contractType = "CLT")))

        assertEquals(ReplyKind.ANSWER, result.reply.kind)
        assertEquals("CLT", result.context.contractType)
    }

    @Test
    fun `thanks with a new question is answered from the policy`() {
        every { reader.read(any(), any(), any()) } returns Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT, person = "Marcos")

        val result = service.reply(request(text = "Obrigado! E se forem 20 dias?"))

        assertEquals(ReplyKind.ANSWER, result.reply.kind)
        verify(exactly = 1) { composer.compose(any()) }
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
    fun `without a home location, asks where the person works when several countries have a policy`() {
        val result = service.reply(request(home = null))

        assertEquals(ReplyKind.CLARIFY, result.reply.kind)
        assertEquals(listOf("BR", "FR"), result.reply.clarify!!.options.map { it.value })
        assertNull(result.context.country, "no location assumed")
        verify(exactly = 0) { composer.compose(any()) }
    }

    @Test
    fun `without a home location, the chip's country answers with that country's rules only`() {
        val result = service.reply(request(home = null, text = "France").copy(override = SituationContext(country = "FR")))

        assertEquals(ReplyKind.ANSWER, result.reply.kind)
        assertEquals(SituationContext(person = "Marcos", country = "FR"), result.context)
        assertEquals(setOf(french, frenchContact), sent.captured.candidates.map { it.rule }.toSet())
    }

    @Test
    fun `without a home location, the place the manager names answers without asking`() {
        every { reader.read(any(), any(), any()) } returns Reading(person = "Marcos", country = "BR", location = "BR-SP")

        val result = service.reply(request(home = null))

        assertEquals(ReplyKind.ANSWER, result.reply.kind)
        assertEquals("BR-SP", result.context.location)
    }

    @Test
    fun `without a home location, a company with one policy country answers without assuming a state`() {
        val brazilOnly = Policy("brazil", clock).apply {
            addFiles(listOf(PolicyFile(UUID.randomUUID(), "ferias.md", 1, clock.instant())))
            markProcessed("ferias.md", listOf(vacation, contact))
            publish()
        }

        val result = service.reply(request(home = null).copy(rules = RuleSource.Live(brazilOnly)))

        assertEquals(ReplyKind.ANSWER, result.reply.kind)
        assertEquals(SituationContext(person = "Marcos", country = "BR"), result.context)
    }

    @Test
    fun `without a home location or any published policy, answers that there is nothing to answer from`() {
        val result = service.reply(request(home = null).copy(rules = RuleSource.Live(Policy("empty", clock))))

        assertEquals(ReplyAssembly.nothingToAnswerFrom(Language.EN_US), result.reply)
        assertNull(result.context.country)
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
        assertEquals("people.br@varanda.example", reply.hrContact!!.text, "the policy's contact rule")
    }

    @Test
    fun `a text that cannot be translated is kept as written, the others are still translated`() {
        val verdict = "Agree the dates with the employee and tell HR before the leave starts."
        val step = "Write down the dates of the leave in the team calendar for the employee."
        every { composer.compose(any()) } returns AnswerDraft(route = Route.SELF_SERVICE, verdict = verdict, nextSteps = listOf(step), citedRefs = listOf("R1"))
        every { translator.translate(verdict, any()) } throws RuntimeException("throttled")
        every { translator.translate(step, Language.FR_FR) } returns "Notez les dates du congé dans le calendrier."

        val reply = service.reply(request().copy(language = Language.FR_FR)).reply

        assertEquals(verdict, reply.verdict)
        assertEquals(listOf("Notez les dates du congé dans le calendrier."), reply.nextSteps)
        assertEquals(listOf(Original(ReplyField.NEXT_STEP, "en", step, index = 0)), reply.originals)
        verify(exactly = 1) { translator.translate(verdict, Language.FR_FR) }
    }

    @Test
    fun `an HR reply whose generic line the HR message replaces is logged as omitted`() {
        every { composer.compose(any()) } returns AnswerDraft(route = Route.HR_ALIGNMENT, verdict = "Align with HR.", citedRefs = listOf("R1"), hrMessage = "Hi team, can we align?")
        val withoutContact = Policy("no-contact", clock).apply {
            addFiles(listOf(PolicyFile(UUID.randomUUID(), "ferias.md", 1, clock.instant())))
            markProcessed("ferias.md", listOf(vacation.copy(id = UUID.randomUUID())))
        }
        val logs = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger(AssistService::class.java) as Logger
        logger.addAppender(logs)

        val reply = try {
            service.reply(request().copy(rules = RuleSource.Fixed(withoutContact.draft!!))).reply
        } finally {
            logger.detachAppender(logs)
        }

        assertNull(reply.hrContact)
        assertEquals(listOf("hr_contact situation=none country=BR outcome=omitted"), logs.list.map { it.formattedMessage }.filter { it.startsWith("hr_contact") })
    }

    @Test
    fun `the situation id reaches the translation logs, and a generic HR contact is logged with ids only`() {
        val situation = UUID.randomUUID()
        val step = "Write down the dates of the leave in the team calendar for the employee."
        every { composer.compose(any()) } returns AnswerDraft(route = Route.HR_ALIGNMENT, verdict = "Oui.", nextSteps = listOf(step), citedRefs = listOf("R1"))
        every { translator.translate(step, any()) } returns "Notez les dates."
        val withoutContact = Policy("no-contact", clock).apply {
            addFiles(listOf(PolicyFile(UUID.randomUUID(), "ferias.md", 1, clock.instant())))
            markProcessed("ferias.md", listOf(vacation.copy(id = UUID.randomUUID())))
        }
        val logs = ListAppender<ILoggingEvent>().apply { start() }
        val loggers = listOf(AssistService::class.java, ReplyTranslator::class.java).map { LoggerFactory.getLogger(it) as Logger }
        loggers.forEach { it.addAppender(logs) }

        val reply = try {
            service.reply(request().copy(language = Language.FR_FR, situationId = situation, rules = RuleSource.Fixed(withoutContact.draft!!))).reply
        } finally {
            loggers.forEach { it.detachAppender(logs) }
        }

        assertEquals("Contactez les RH", reply.hrContact!!.text)
        val lines = logs.list.map { it.level to it.formattedMessage }
        assertTrue(Level.INFO to "hr_contact situation=$situation country=BR outcome=generic" in lines, "$lines")
        assertTrue(Level.INFO to "reply_language situation=$situation outcome=complete translated=1 kept=0" in lines, "$lines")
        assertTrue(lines.none { step in it.second })
    }

    @Test
    fun `a reply in the manager's language calls no translation`() {
        service.reply(request())

        verify(exactly = 0) { translator.translate(any(), any()) }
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
