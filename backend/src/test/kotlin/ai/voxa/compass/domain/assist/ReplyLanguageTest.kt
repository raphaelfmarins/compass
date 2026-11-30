package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.situation.Clarify
import ai.voxa.compass.domain.situation.ClarifyField
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.ReplyField
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReplyLanguageTest {
    private val english = "Harassment, discrimination or misconduct reports are HR-led. The manager must escalate within 24 hours (see POL-12)."
    private val portuguese = "Oriente o colaborador a entregar o atestado médico e alinhe o afastamento com o RH."
    private val reply = Reply(
        ReplyKind.ANSWER,
        route = Route.HR_ALIGNMENT,
        verdict = portuguese,
        why = "The employee must send the medical certificate to the manager within 48 hours.",
        nextSteps = listOf(english, "Peça o atestado.", portuguese),
        wellbeing = "Offer the Wellbeing Pass for therapy sessions if the employee wants it.",
        hrMessage = "Olá, time de RH. O colaborador está de atestado por 15 dias após as férias.",
    )
    private val calls = mutableListOf<Triple<ReplyField, String, String>>()

    private fun translate(field: ReplyField, from: String, text: String): String? {
        calls += Triple(field, from, text)
        return "Tradução para o português do texto original (ver POL-12)."
    }

    @Test
    fun `translates every text written in another language and keeps its original`() {
        val local = ReplyLanguage.inLanguage(reply, Language.PT_BR, ::translate)

        assertEquals(portuguese, local.verdict)
        assertEquals("Tradução para o português do texto original.", local.why, "internal ids stripped from the translation")
        assertEquals(listOf("Tradução para o português do texto original.", "Peça o atestado.", portuguese), local.nextSteps)
        assertEquals("Tradução para o português do texto original.", local.wellbeing)
        assertEquals(reply.hrMessage, local.hrMessage)
        assertEquals(
            listOf(
                Original(ReplyField.WHY, "en", reply.why!!),
                Original(ReplyField.NEXT_STEP, "en", english, index = 0),
                Original(ReplyField.WELLBEING, "en", reply.wellbeing!!),
            ),
            local.originals,
        )
        assertEquals(listOf(ReplyField.WHY, ReplyField.NEXT_STEP, ReplyField.WELLBEING), calls.map { it.first })
    }

    @Test
    fun `a text that could not be translated is kept as written`() {
        val local = ReplyLanguage.inLanguage(reply, Language.PT_BR) { _, _, _ -> null }

        assertEquals(reply.nextSteps, local.nextSteps)
        assertEquals(reply.why, local.why)
        assertTrue(local.originals.isEmpty())
    }

    @Test
    fun `a reply already in the answer language is left alone`() {
        val local = Reply(ReplyKind.ANSWER, route = Route.SELF_SERVICE, verdict = portuguese, nextSteps = listOf("Peça o atestado."))

        assertEquals(local, ReplyLanguage.inLanguage(local, Language.PT_BR, ::translate))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `translates the clarifying question too`() {
        val asking = Reply.clarifying(Clarify(ClarifyField.CONTRACT, "Is the employee on a CLT contract or an apprentice contract?", emptyList()))

        val local = ReplyLanguage.inLanguage(asking, Language.FR_FR) { _, _, _ -> "Le salarié est-il en CDI ou en contrat d'apprentissage ?" }

        assertEquals("Le salarié est-il en CDI ou en contrat d'apprentissage ?", local.clarify!!.question)
        assertEquals(ReplyField.CLARIFY_QUESTION, local.originals.single().field)
    }

    @Test
    fun `tells a foreign text only when it is long enough`() {
        assertEquals("en", ReplyLanguage.foreignLanguage(english, Language.PT_BR))
        assertNull(ReplyLanguage.foreignLanguage("Talk to the employee.", Language.PT_BR), "too short to tell")
        assertNull(ReplyLanguage.foreignLanguage(portuguese, Language.PT_BR))
        assertSame(null, ReplyLanguage.foreignLanguage(english, Language.EN_US))
    }
}
