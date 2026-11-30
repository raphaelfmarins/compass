package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.situation.CheckStatus
import ai.voxa.compass.domain.situation.CheckedPolicy
import ai.voxa.compass.domain.situation.Clarify
import ai.voxa.compass.domain.situation.ClarifyField
import ai.voxa.compass.domain.situation.HrContact
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.ReplyField
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.domain.situation.Trace
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReplyLanguageTest {
    private val english = "Harassment, discrimination or misconduct reports are HR-led. The manager must escalate within 24 hours (see POL-12)."
    private val portuguese = "Oriente o colaborador a entregar o atestado médico e alinhe o afastamento com o RH."
    private val why = "The employee must send the medical certificate to the manager within 48 hours."
    private val wellbeing = "Offer the Wellbeing Pass for therapy sessions if the employee wants it."
    private val contact = "Report it to the HRBP of the store, by phone, on the same day."
    private val assumption = "Assumed the employee is on a CLT contract with the full balance."
    private val because = "The union agreement gives the employee more days than the global policy."
    private val reply = Reply(
        ReplyKind.ANSWER,
        route = Route.HR_ALIGNMENT,
        verdict = portuguese,
        why = why,
        nextSteps = listOf(english, "Peça o atestado.", portuguese),
        wellbeing = wellbeing,
        hrContact = HrContact(contact, emails = listOf("hr@varanda.example")),
        hrMessage = "Olá, time de RH. O colaborador está de atestado por 15 dias após as férias.",
        trace = Trace(
            SituationContext(),
            listOf(CheckedPolicy("global", CheckStatus.APPLIED), CheckedPolicy("leave", CheckStatus.OVERRIDDEN, because)),
            null,
            listOf("Peça o atestado.", assumption),
        ),
    )
    private val batches = mutableListOf<List<Original>>()

    private fun translateAll(texts: List<Original>): List<String?> {
        batches += texts
        return texts.map { "Tradução para o português do texto ${it.field} (ver POL-12)." }
    }

    @Test
    fun `translates every text written in another language in one batch and keeps its original`() {
        val local = ReplyLanguage.inLanguage(reply, Language.PT_BR, ::translateAll)

        assertEquals(portuguese, local.verdict)
        assertEquals("Tradução para o português do texto WHY.", local.why, "document ids stripped from the translation")
        assertEquals(listOf("Tradução para o português do texto NEXT_STEP.", "Peça o atestado.", portuguese), local.nextSteps)
        assertEquals("Tradução para o português do texto WELLBEING.", local.wellbeing)
        assertEquals("Tradução para o português do texto HR_CONTACT.", local.hrContact!!.text)
        assertEquals(listOf("hr@varanda.example"), local.hrContact!!.emails)
        assertEquals(reply.hrMessage, local.hrMessage)
        assertEquals(listOf("Peça o atestado.", "Tradução para o português do texto ASSUMPTION."), local.trace!!.assumptions)
        assertEquals("Tradução para o português do texto OVERRIDDEN_BECAUSE.", local.trace!!.policiesChecked[1].note)
        val expected = listOf(
            Original(ReplyField.WHY, "en", why),
            Original(ReplyField.NEXT_STEP, "en", english, index = 0),
            Original(ReplyField.WELLBEING, "en", wellbeing),
            Original(ReplyField.HR_CONTACT, "en", contact),
            Original(ReplyField.ASSUMPTION, "en", assumption, index = 1),
            Original(ReplyField.OVERRIDDEN_BECAUSE, "en", because, index = 1),
        )
        assertEquals(expected, local.originals)
        assertEquals(listOf(expected), batches, "one batch with every foreign text")
    }

    @Test
    fun `a text that could not be translated is kept as written, the others are still translated`() {
        val local = ReplyLanguage.inLanguage(reply, Language.PT_BR) { texts -> texts.map { if (it.field == ReplyField.WHY) null else "Traduzido." } }

        assertEquals(why, local.why)
        assertEquals("Traduzido.", local.wellbeing)
        assertTrue(local.originals.none { it.field == ReplyField.WHY })
        assertEquals(5, local.originals.size)
    }

    @Test
    fun `a blank translation is not used`() {
        val local = ReplyLanguage.inLanguage(reply, Language.PT_BR) { texts -> texts.map { " " } }

        assertEquals(reply.nextSteps, local.nextSteps)
        assertTrue(local.originals.isEmpty())
    }

    @Test
    fun `a reply already in the answer language is returned as is, without calling the translator`() {
        val local = Reply(ReplyKind.ANSWER, route = Route.SELF_SERVICE, verdict = portuguese, nextSteps = listOf("Peça o atestado."))

        assertSame(local, ReplyLanguage.inLanguage(local, Language.PT_BR, ::translateAll))
        assertTrue(batches.isEmpty())
    }

    @Test
    fun `translates the clarifying question too`() {
        val asking = Reply.clarifying(Clarify(ClarifyField.CONTRACT, "Is the employee on a CLT contract or an apprentice contract?", emptyList()))

        val local = ReplyLanguage.inLanguage(asking, Language.FR_FR) { texts -> texts.map { "Le salarié est-il en CDI ou en contrat d'apprentissage ?" } }

        assertEquals("Le salarié est-il en CDI ou en contrat d'apprentissage ?", local.clarify!!.question)
        assertEquals(ReplyField.CLARIFY_QUESTION, local.originals.single().field)
    }

    @Test
    fun `tells a foreign text only when it is long enough and its language clearly dominates`() {
        assertEquals("en", ReplyLanguage.foreignLanguage(english, Language.PT_BR))
        assertNull(ReplyLanguage.foreignLanguage("Talk to the employee.", Language.PT_BR), "too short to tell")
        assertNull(ReplyLanguage.foreignLanguage(portuguese, Language.PT_BR))
        assertNull(ReplyLanguage.foreignLanguage(english, Language.EN_US))
        assertNull(
            ReplyLanguage.foreignLanguage("A política diz \"the manager must escalate to the HR team within 24 hours of the report\" e o RH conduz.", Language.PT_BR),
            "a Portuguese sentence quoting an English clause",
        )
        assertNull(
            ReplyLanguage.foreignLanguage("O manager deve falar com o time and the employee for the return to work.", Language.PT_BR),
            "mixed, no language dominates",
        )
    }
}
