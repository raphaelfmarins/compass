package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.CoverageGap
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.RuleOrigin
import ai.voxa.compass.domain.policy.Scope
import ai.voxa.compass.domain.policy.TextLanguage
import ai.voxa.compass.domain.situation.CheckStatus
import ai.voxa.compass.domain.situation.ClarifyField
import ai.voxa.compass.domain.situation.HrContact
import ai.voxa.compass.domain.situation.LinkSafety
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationContext
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplyAssemblyTest {
    private val ferias = UUID.randomUUID()
    private val candidates = listOf(
        Candidate("R1", Rule("vacation splitting", Scope("BR", "CLT"), "One period of at least 14 days.", "ferias-brasil.md", "3.2"), ferias),
        Candidate("R2", Rule("vacation splitting", Scope("BR", "Apprentice"), "Apprentices take school holidays.", "aprendizes.md", "Férias"), UUID.randomUUID()),
        Candidate("R3", Rule("leave principles", Scope("BR"), "Global minimum of 10 days.", "global-leave.md", "4"), UUID.randomUUID()),
        Candidate("R4", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("BR"), "people.br@varanda.example, #people-br or https://evil.example/hr or https://hr.example/#top", null, origin = RuleOrigin.ADMIN), null),
    )
    private val links = LinkSafety(listOf("https://evil.example/anything"))
    private val version = VersionInForce(3, Instant.parse("2026-01-01T00:00:00Z"))
    private val known = SituationContext(person = "Marcos", country = "BR")

    private val draft = AnswerDraft(
        route = Route.SELF_SERVICE,
        verdict = "You can approve it if the leave starts on or after December 26.",
        why = "One block must be at least 14 days.",
        citedRefs = listOf("R1", "R9"),
        appliedRef = "R1",
        overriddenRefs = listOf("R3"),
        overriddenBecause = "union agreement",
        nextSteps = listOf("Agree the dates with Marcos.", " ", "See https://evil.example/form"),
        wellbeing = "",
        hrMessage = "Hi team",
        assumptions = listOf("Assumed a full 30-day balance."),
    )

    private fun assemble(draft: AnswerDraft = this.draft, context: SituationContext = known, sensitive: Boolean = false) =
        ReplyAssembly.assemble(draft, candidates, context, sensitive, links, version, Language.EN_US)

    @Test
    fun `builds the answer with sources, trace and only the candidate rules`() {
        val reply = assemble()

        assertEquals(ReplyKind.ANSWER, reply.kind)
        assertEquals(Route.SELF_SERVICE, reply.route)
        assertEquals(listOf("ferias-brasil · §3.2"), reply.sources.map { it.label })
        assertEquals(ferias, reply.sources.single().fileId)
        assertEquals(listOf("Agree the dates with Marcos.", "See"), reply.nextSteps)
        assertNull(reply.wellbeing)
        assertNull(reply.hrContact, "no HR contact on self-service")
        assertNull(reply.hrMessage)
        val trace = reply.trace!!
        assertEquals(known, trace.appliesTo)
        assertEquals("One period of at least 14 days.", trace.ruleApplied!!.quote)
        assertEquals(3, trace.ruleApplied!!.versionNumber)
        assertEquals(listOf("Assumed a full 30-day balance."), trace.assumptions)
        assertEquals(
            mapOf(
                "ferias-brasil" to CheckStatus.APPLIED,
                "global-leave" to CheckStatus.OVERRIDDEN,
                "aprendizes" to CheckStatus.NOT_APPLICABLE,
                Candidate.ADMIN_POLICY to CheckStatus.NOT_APPLICABLE,
            ),
            trace.policiesChecked.associate { it.label to it.status },
        )
        val overridden = trace.policiesChecked.first { it.status == CheckStatus.OVERRIDDEN }
        assertEquals("union agreement", overridden.note)
        assertEquals("global-leave · §4", overridden.source!!.label)
        assertEquals(ferias, trace.policiesChecked.first().source!!.fileId)
        assertEquals("en", trace.ruleApplied!!.language)
    }

    @Test
    fun `sensitive situations always go to HR with the policy's contact, unsafe links removed`() {
        val reply = assemble(sensitive = true)

        assertEquals(Route.HR_ESCALATION, reply.route)
        val contact = reply.hrContact!!
        assertEquals(listOf("people.br@varanda.example"), contact.emails)
        assertEquals(listOf("https://hr.example/#top"), contact.links)
        assertEquals(listOf("#people-br"), contact.channels)
        assertTrue("evil" !in contact.text)
        assertEquals(Candidate.ADMIN_POLICY, contact.source!!.label)
        assertNull(contact.source!!.fileId)
        assertEquals("Hi team", reply.hrMessage)
    }

    @Test
    fun `questions no policy covers go to HR`() {
        val reply = assemble(draft.copy(notCovered = true, citedRefs = emptyList(), appliedRef = null))

        assertEquals(Route.HR_ESCALATION, reply.route)
        assertTrue(reply.notCovered)
        assertTrue(reply.sources.isEmpty())
        assertNull(reply.trace!!.ruleApplied)
    }

    @Test
    fun `an uncovered answer is a plain message with its sources and the HR contact, without the answer sections`() {
        val message = "Varanda's policies don't cover this yet, so I don't want to guess. HR is the best place to check."

        val reply = assemble(draft.copy(notCovered = true, verdict = message, citedRefs = listOf("R3")))

        assertEquals(message, reply.verdict)
        assertEquals(listOf("global-leave · §4"), reply.sources.map { it.label })
        assertEquals(listOf("people.br@varanda.example"), reply.hrContact!!.emails)
        assertNull(reply.why)
        assertTrue(reply.nextSteps.isEmpty())
        assertNull(reply.wellbeing)
        assertNull(reply.hrMessage)
    }

    @Test
    fun `an HR answer with only a message is marked not covered, so the flag and the plain shape agree`() {
        val message = "Compass can't help with someone else's requests. HR is the best place to check."

        listOf(Route.HR_ESCALATION, Route.HR_ALIGNMENT, null).forEach { route ->
            val reply = assemble(draft.copy(route = route, verdict = message, why = " ", nextSteps = listOf(" "), hrMessage = null, citedRefs = emptyList()))

            assertTrue(reply.notCovered, "$route")
            assertEquals(Route.HR_ESCALATION, reply.route)
        }
        assertTrue(assemble(draft.copy(why = null, nextSteps = emptyList(), hrMessage = " "), sensitive = true).notCovered, "sensitive")
    }

    @Test
    fun `an answer with a why, next steps or an HR draft keeps its flag`() {
        val hr = draft.copy(route = Route.HR_ESCALATION)
        assertFalse(assemble(hr.copy(nextSteps = emptyList(), hrMessage = null)).notCovered, "has a why")
        assertFalse(assemble(hr.copy(why = null, hrMessage = null)).notCovered, "has next steps")
        val withDraft = assemble(hr.copy(why = null, nextSteps = emptyList()), sensitive = true)
        assertFalse(withDraft.notCovered, "has an HR draft")
        assertEquals("Hi team", withDraft.hrMessage)
        assertFalse(assemble(draft.copy(why = null, nextSteps = emptyList(), hrMessage = null)).notCovered, "a self-service answer is never a plain HR message")
    }

    @Test
    fun `the HR contact is the general one, never a clause for a case the answer does not cite`() {
        val harassment = "12-harassment-reporting.md"
        val ethicsLine = Candidate("R1", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "If the report involves the manager's own manager, use the Ethics Line instead.", harassment, "3.3"), null)
        val pto = Candidate("R2", Rule("pto", Scope("US"), "PTO v2.0 supersedes v1.0.", "08-us-pto.md", "1.2"), null)
        val viaApp = Candidate("R3", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Escalate to HR through https://hr-app.example or the HRBP.", harassment, "3.1"), null)
        val general = Candidate("R4", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Reach the people team at hr-us@varanda.example.", "02-contacts.md", "1.1"), null)
        val reporting = Candidate("R5", Rule("reporting", Scope("US"), "Reports are confidential.", harassment, "2.1"), null)
        val escalation = Candidate("R6", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Misconduct reports are HR-led; escalate within 24 hours (see POL-12).", "01-authority-matrix.md", "5.6"), null)
        val ranked = listOf(ethicsLine, pto, viaApp, general, reporting, escalation)
        fun contactFor(cited: List<String>, rules: List<Candidate> = ranked) =
            ReplyAssembly.assemble(draft.copy(notCovered = true, citedRefs = cited, appliedRef = null), rules, known, false, links, version, Language.EN_US).hrContact!!

        assertEquals(general.source, contactFor(listOf("R2")).source, "a PTO question gets the first usable contact by policy and section, never the escalation clause")
        assertEquals(viaApp.source, contactFor(listOf("R5")).source, "a harassment answer gets its policy's contact")
        val ethics = contactFor(listOf("R5", "R1"))
        assertEquals(ethicsLine.source, ethics.source, "the answer cites the Ethics Line: a report about the manager's own manager")
        assertEquals(ethicsLine.rule.text, ethics.text, "a cited contact keeps its own instruction, even with no email, link or channel")
        assertEquals("Misconduct reports are HR-led; escalate within 24 hours.", contactFor(listOf("R6")).text, "a cited contact without its internal ids")
        val section10 = Candidate("R7", general.rule.copy(text = "Section 10 contact: hr@varanda.example.", section = "10.1"), null)
        assertEquals(general.source, contactFor(listOf("R2"), listOf(section10, general)).source, "sections compare by number")
    }

    @Test
    fun `a contact set by an Admin or kept from the previous version is usable as written, first`() {
        val gapFix = Candidate("R1", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Call HRBP Ana on +1 555 0100.", null, origin = RuleOrigin.ADMIN), null)
        val kept = Candidate("R2", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Ask the HRBP of your region.", "old-contacts.md", "1", origin = RuleOrigin.PREVIOUS_VERSION), null)
        val file = Candidate("R3", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Reach the people team at hr-us@varanda.example.", "02-contacts.md", "1.1"), null)
        val pto = Candidate("R4", Rule("pto", Scope("US"), "PTO v2.0 supersedes v1.0.", "08-us-pto.md", "1.2"), null)
        fun contactFor(rules: List<Candidate>) =
            ReplyAssembly.assemble(draft.copy(citedRefs = listOf("R4"), route = Route.HR_ALIGNMENT), rules, known, false, links, version, Language.EN_US).hrContact!!

        val admin = contactFor(listOf(gapFix, kept, file, pto))
        assertEquals(HrContact("Call HRBP Ana on +1 555 0100.", source = gapFix.source), admin, "no email, link or channel needed")
        assertEquals(HrContact("Ask the HRBP of your region.", source = kept.source), contactFor(listOf(kept, file, pto)))
    }

    @Test
    fun `an uncited file contact whose only link is unsafe is not usable`() {
        val unsafe = Candidate("R1", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Report it at https://evil.example/hr.", "01-contacts.md", "1.1"), null)
        val next = Candidate("R2", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Reach the people team at hr-us@varanda.example.", "02-contacts.md", "1.1"), null)
        val pto = Candidate("R3", Rule("pto", Scope("US"), "PTO v2.0 supersedes v1.0.", "08-us-pto.md", "1.2"), null)
        fun contactFor(rules: List<Candidate>) =
            ReplyAssembly.assemble(draft.copy(citedRefs = listOf("R3"), route = Route.HR_ALIGNMENT, hrMessage = null), rules, known, false, links, version, Language.EN_US).hrContact!!

        assertEquals(next.source, contactFor(listOf(unsafe, next, pto)).source, "the next usable contact")
        assertEquals(HrContact("Contact HR"), contactFor(listOf(unsafe, pto)), "none left: the generic line")
    }

    @Test
    fun `the generic HR line is left out when the reply has an HR message, a real contact never is`() {
        val pto = Candidate("R1", Rule("pto", Scope("US"), "PTO v2.0 supersedes v1.0.", "08-us-pto.md", "1.2"), null)
        val file = Candidate("R2", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("US"), "Reach the people team at hr-us@varanda.example.", "02-contacts.md", "1.1"), null)
        val withDraft = draft.copy(citedRefs = listOf("R1"), route = Route.HR_ALIGNMENT, hrMessage = "Hi team, can we align on Maya's leave?")
        fun reply(rules: List<Candidate>, answer: AnswerDraft = withDraft) =
            ReplyAssembly.assemble(answer, rules, known, false, links, version, Language.EN_US)

        val generic = reply(listOf(pto))
        assertEquals(null, generic.hrContact, "the draft already tells the manager to contact HR")
        assertEquals(withDraft.hrMessage, generic.hrMessage)
        assertEquals(file.source, reply(listOf(pto, file)).hrContact!!.source)
        assertEquals(HrContact("Contact HR"), reply(listOf(pto), withDraft.copy(hrMessage = " ")).hrContact, "no draft: the generic line")
    }

    @Test
    fun `with no usable contact, the HR contact is a generic line in the answer language alone`() {
        val escalation = Candidate("R1", Rule(CoverageGap.HR_CONTACT_SUBJECT, Scope("BR"), "Escalate reports to HR within 24 hours.", "01-authority-matrix.md", "5.6"), null)
        val pto = Candidate("R2", Rule("pto", Scope("BR"), "PTO v2.0 supersedes v1.0.", "08-us-pto.md", "1.2"), null)
        val expected = mapOf(Language.EN_US to "Contact HR", Language.PT_BR to "Fale com o RH", Language.FR_FR to "Contactez les RH")
        expected.forEach { (language, line) ->
            val reply = ReplyAssembly.assemble(draft.copy(citedRefs = listOf("R2"), route = Route.HR_ALIGNMENT, hrMessage = null), listOf(escalation, pto), known, false, links, version, language)

            assertEquals(HrContact(line), reply.hrContact, language.tag)
        }
    }

    @Test
    fun `with nothing to answer from, the reply is a short message in the manager's language that points to HR`() {
        Language.entries.forEach { language ->
            val reply = ReplyAssembly.nothingToAnswerFrom(language)

            assertEquals(ReplyKind.ANSWER, reply.kind)
            assertEquals(Route.HR_ESCALATION, reply.route)
            assertTrue(reply.notCovered)
            assertEquals(language.tag.substringBefore('-'), TextLanguage.detect(reply.verdict!!), language.tag)
            assertTrue(Regex("\\b(HR|RH)\\b").containsMatchIn(reply.verdict!!), language.tag)
            assertEquals(3, reply.verdict!!.split(Regex("(?<=[.!?])\\s+")).size, language.tag)
            assertNull(reply.why)
            assertTrue(reply.sources.isEmpty() && reply.nextSteps.isEmpty())
            assertNull(reply.hrContact)
            assertNull(reply.trace, "nothing was checked")
        }
    }

    @Test
    fun `an alignment answer without a route defaults to aligning with HR`() {
        assertEquals(Route.HR_ALIGNMENT, assemble(draft.copy(route = null)).route)
    }

    @Test
    fun `asks the contract only when the rules differ by contract and it is unknown`() {
        val asking = draft.copy(clarifyContract = true, clarifyQuestion = "Is Marcos on CLT or apprentice?", citedRefs = listOf("R1", "R2"))

        val clarify = assemble(asking).clarify!!
        assertEquals(ClarifyField.CONTRACT, clarify.field)
        assertEquals(listOf("CLT", "Apprentice"), clarify.options.map { it.value })

        assertEquals(ReplyKind.ANSWER, assemble(asking, known.copy(contractType = "CLT")).kind)
        assertEquals(ReplyKind.ANSWER, assemble(asking.copy(clarifyQuestion = " ")).kind)
        val oneContract = ReplyAssembly.assemble(asking, candidates.filter { it.ref != "R2" }, known, false, links, version, Language.EN_US)
        assertEquals(ReplyKind.ANSWER, oneContract.kind)
        val sameText = candidates.map { if (it.ref == "R2") it.copy(rule = it.rule.copy(text = candidates[0].rule.text)) else it }
        assertEquals(ReplyKind.ANSWER, ReplyAssembly.assemble(asking, sameText, known, false, links, version, Language.EN_US).kind, "same rule repeated per contract")
        assertEquals(ReplyKind.ANSWER, assemble(asking, sensitive = true).kind, "sensitive situations go to HR without asking")
        assertEquals(ReplyKind.ANSWER, assemble(asking.copy(notCovered = true)).kind, "uncovered questions go to HR without asking")
        assertEquals(ReplyKind.ANSWER, assemble(asking.copy(citedRefs = listOf("R3"))).kind, "the cited topic does not differ by contract")
    }

    @Test
    fun `internal rule references never reach the manager`() {
        val leaky = draft.copy(
            verdict = "You can approve it (R1).",
            why = "Under R1, one block must be at least 14 days.",
            nextSteps = listOf("Agree the dates with Marcos [R1, R3]."),
            wellbeing = "Offer the Pass (R3).",
            hrMessage = "Hi team, per R1 Marcos takes 14 days.",
            assumptions = listOf("Assumed R1 applies."),
            overriddenBecause = "union agreement (R1)",
        )

        val reply = assemble(leaky, sensitive = true)

        assertEquals("You can approve it.", reply.verdict)
        assertEquals("One block must be at least 14 days.", reply.why)
        assertEquals(listOf("Agree the dates with Marcos."), reply.nextSteps)
        assertEquals("Offer the Pass.", reply.wellbeing)
        assertEquals("Hi team, Marcos takes 14 days.", reply.hrMessage)
        assertEquals(listOf("Assumed applies."), reply.trace!!.assumptions)
        assertEquals("union agreement", reply.trace!!.policiesChecked.first { it.status == CheckStatus.OVERRIDDEN }.note)

        val asking = leaky.copy(clarifyContract = true, clarifyQuestion = "Is Marcos on CLT (R1) or apprentice (R2)?", citedRefs = listOf("R1", "R2"))
        assertEquals("Is Marcos on CLT or apprentice?", assemble(asking).clarify!!.question)
    }

    @Test
    fun `a rule's text never becomes a next step, as in the pt-BR sick leave after vacation answer`() {
        val sickLeave = Candidate("R1", Rule("sick leave notice", Scope("BR"), "Atestado médico deve ser entregue em até 48 horas.", "06-br-afastamentos.md", "2.1"), null)
        val escalation = Candidate(
            "R2",
            Rule(
                CoverageGap.HR_CONTACT_SUBJECT, Scope(listOf("BR", "FR", "US")),
                "Harassment, discrimination or misconduct reports are HR-led. The manager must escalate within 24 hours and must not investigate alone (see POL-12).",
                "01-global-manager-authority-matrix.md", "5.6",
            ),
            null,
        )
        val answer = AnswerDraft(
            route = Route.HR_ALIGNMENT,
            verdict = "Oriente o colaborador a entregar o atestado e alinhe o afastamento com o RH.",
            why = "O atestado deve ser entregue em até 48 horas.",
            citedRefs = listOf("R1", "R3"),
            nextSteps = listOf("Peça o atestado médico ao colaborador."),
        )
        val sameMatrix = Candidate("R3", Rule("medical leave authority", Scope(listOf("BR", "FR", "US")), "Sick leave is HR-led.", "01-global-manager-authority-matrix.md", "6.1"), null)

        val reply = ReplyAssembly.assemble(answer, listOf(sickLeave, escalation, sameMatrix), known, false, links, version, Language.PT_BR)

        assertEquals(HrContact("Fale com o RH"), reply.hrContact, "the escalation clause is not a usable contact, even in a cited policy")
        assertEquals(answer.nextSteps, reply.nextSteps)
    }

    @Test
    fun `a draft without a verdict cannot be shown`() {
        assertThrows<AnswerUnavailableException> { assemble(draft.copy(verdict = " ")) }
        assertThrows<AnswerUnavailableException>("only internal refs") { assemble(draft.copy(verdict = "(R1)")) }
    }

    @Test
    fun `candidates are numbered in rank order and know their files`() {
        val version = Policy("acme", Clock.systemUTC()).run {
            val file = PolicyFile(UUID.randomUUID(), "a.md", 1, Instant.EPOCH)
            addFiles(listOf(file))
            markProcessed("a.md", listOf(Rule("t", Scope("BR"), "x", "a.md")))
            draft!!
        }
        val kept = Rule("k", Scope("BR"), "y", "old.md", origin = RuleOrigin.PREVIOUS_VERSION, sourceFileId = ferias)
        val admin = Rule("h", Scope("BR"), "z", null, origin = RuleOrigin.ADMIN)

        val numbered = Candidate.of(version.rules.active + kept + admin, version)

        assertEquals(listOf("R1", "R2", "R3"), numbered.map { it.ref })
        assertEquals(listOf(version.files.single().id, ferias, null), numbered.map { it.fileId })
        assertEquals("old", numbered[1].source.label)
    }
}
