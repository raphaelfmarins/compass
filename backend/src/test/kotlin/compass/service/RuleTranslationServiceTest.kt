package compass.service

import compass.domain.access.Language
import compass.domain.policy.Rule
import compass.domain.policy.Scope
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RuleTranslationServiceTest {
    private val translator = mockk<Translator>()
    private val store = mockk<RuleTranslationStore>(relaxed = true)
    private val service = RuleTranslationService(translator, store, parallelism = 2)

    private val vacation = rule("As férias podem ser fracionadas; um dos períodos deve ter no mínimo 14 dias.")
    private val overtime = rule("As horas extras são limitadas a 2 horas por dia para os empregados.")
    private val english = rule("The employee must request time off 14 days in advance.")
    private val unclear = rule("CLT")

    private fun rule(text: String) = Rule("time", Scope("BR"), text, "f.md")

    @Test
    fun `lists only stored translations of the rules written in another language, without calling the model`() {
        every { store.find(setOf(vacation.id, overtime.id), Language.EN_US) } returns mapOf(vacation.id to "Vacation can be split.")

        val stored = service.stored(listOf(vacation, overtime, english, unclear, overtime), Language.EN_US)

        assertEquals(mapOf(vacation.id to RuleTranslation("pt", "Vacation can be split.")), stored)
        verify(exactly = 0) { translator.translate(any(), any()) }
    }

    @Test
    fun `rules in the list language need no lookup`() {
        assertEquals(emptyMap(), service.stored(listOf(vacation, unclear), Language.PT_BR))
        verify(exactly = 0) { store.find(any(), any()) }
    }

    @Test
    fun `a store that cannot be read lists no translations`() {
        every { store.find(any(), any()) } throws IllegalStateException("db down")

        assertEquals(emptyMap(), service.stored(listOf(vacation), Language.EN_US))
    }

    @Test
    fun `translates each text into every other UI language, trimmed, reporting each call`() {
        every { translator.translate(vacation.text, Language.EN_US) } returns " Vacation can be split. "
        every { translator.translate(vacation.text, Language.FR_FR) } returns "Les congés peuvent être fractionnés."
        every { translator.translate(english.text, Language.PT_BR) } returns "O empregado deve pedir folga."
        every { translator.translate(english.text, Language.FR_FR) } returns "Le salarié doit demander un congé."
        val reported = mutableListOf<Pair<Int, Int>>()

        val translations = service.translate(listOf(vacation.text, english.text, unclear.text)) { done, total -> reported += done to total }

        assertEquals(
            listOf(
                mapOf(Language.EN_US to "Vacation can be split.", Language.FR_FR to "Les congés peuvent être fractionnés."),
                mapOf(Language.PT_BR to "O empregado deve pedir folga.", Language.FR_FR to "Le salarié doit demander un congé."),
                emptyMap(),
            ),
            translations,
        )
        assertEquals(listOf(1 to 4, 2 to 4, 3 to 4, 4 to 4), reported)
    }

    @Test
    fun `a short or mixed-language rule is translated and listed from the language most of its common words are in`() {
        val mixed = rule("Dispensa sem justa causa requires notice (aviso prévio) and full severance; HR calculates.")
        every { translator.translate(mixed.text, Language.PT_BR) } returns "A dispensa sem justa causa exige aviso prévio."
        every { translator.translate(mixed.text, Language.FR_FR) } returns "Le licenciement exige un préavis."
        every { store.find(setOf(mixed.id), Language.PT_BR) } returns mapOf(mixed.id to "A dispensa sem justa causa exige aviso prévio.")

        val translations = service.translate(listOf(mixed.text))
        val stored = service.stored(listOf(mixed), Language.PT_BR)

        assertEquals(setOf(Language.PT_BR, Language.FR_FR), translations.single().keys)
        assertEquals(mapOf(mixed.id to RuleTranslation("en", "A dispensa sem justa causa exige aviso prévio.")), stored)
    }

    @Test
    fun `a failed or blank translation is left out`() {
        every { translator.translate(vacation.text, Language.EN_US) } throws IllegalStateException("throttled")
        every { translator.translate(vacation.text, Language.FR_FR) } returns "  "
        every { translator.translate(overtime.text, Language.EN_US) } returns "Overtime is capped."
        every { translator.translate(overtime.text, Language.FR_FR) } returns "Les heures sont limitées."

        val translations = service.translate(listOf(vacation.text, overtime.text))

        assertEquals(emptyMap(), translations[0])
        assertEquals(2, translations[1].size)
    }

    @Test
    fun `when no translation can be made at all, translating fails so it can be retried`() {
        every { translator.translate(any(), any()) } throws IllegalStateException("model down")

        assertThrows<TranslationUnavailableException> { service.translate(listOf(vacation.text, overtime.text)) }
    }

    @Test
    fun `nothing to translate is not a failure`() {
        assertEquals(listOf(emptyMap()), service.translate(listOf(unclear.text)))
        assertEquals(emptyList(), service.translate(emptyList()))
    }

    @Test
    fun `never runs more model calls at a time than its parallelism`() {
        val running = AtomicInteger()
        val peak = AtomicInteger()
        every { translator.translate(any(), any()) } answers {
            peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            Thread.sleep(20)
            running.decrementAndGet()
            "Translated."
        }

        service.translate(List(5) { "${vacation.text} ($it)" })

        assertTrue(peak.get() in 1..2, "peak ${peak.get()}")
    }

    @Test
    fun `the same text is translated once per language, as for the per-country copies of a global rule`() {
        every { translator.translate(vacation.text, any()) } answers { "[${secondArg<Language>().tag}]" }

        val translations = service.translate(List(3) { vacation.text })

        assertEquals(List(3) { mapOf(Language.EN_US to "[en-US]", Language.FR_FR to "[fr-FR]") }, translations)
        verify(exactly = 2) { translator.translate(any(), any()) }
    }

    @Test
    fun `fills only the missing translations of rules and stores them`() {
        every { store.find(any(), any()) } returns emptyMap()
        every { store.find(listOf(vacation.id), Language.EN_US) } returns mapOf(vacation.id to "Vacation can be split.")
        every { translator.translate(vacation.text, Language.FR_FR) } returns "Les congés."
        every { translator.translate(english.text, Language.PT_BR) } returns "O empregado."
        every { translator.translate(english.text, Language.FR_FR) } throws IllegalStateException("throttled")

        val filled = service.fillMissing(listOf(vacation, english, unclear, vacation))

        assertEquals(TranslationFill(stored = 2, failed = 1), filled)
        verify(exactly = 2) { store.save(any(), any(), any()) }
        verify { store.save(vacation.id, Language.FR_FR, "Les congés.") }
        verify { store.save(english.id, Language.PT_BR, "O empregado.") }
        verify(exactly = 0) { translator.translate(vacation.text, Language.EN_US) }
    }

    @Test
    fun `rules already translated into every language need no model call`() {
        every { store.find(any(), any()) } answers { firstArg<Collection<java.util.UUID>>().associateWith { "Translated." } }

        assertEquals(TranslationFill(stored = 0, failed = 0), service.fillMissing(listOf(vacation, english)))
        verify(exactly = 0) { translator.translate(any(), any()) }
    }

    @Test
    fun `a rule copied under a new id gets the stored translations of the rules with its text, without a model call`() {
        val kept = vacation.copy(id = java.util.UUID.randomUUID())
        val other = overtime.copy(id = java.util.UUID.randomUUID())

        service.copyToCopies(listOf(kept, other), existing = listOf(vacation, overtime, english, kept))

        verify { store.copy(listOf(vacation.id), kept.id) }
        verify { store.copy(listOf(overtime.id), other.id) }
        verify(exactly = 0) { translator.translate(any(), any()) }
    }

    @Test
    fun `a new rule whose text no other rule has copies nothing`() {
        service.copyToCopies(listOf(vacation), existing = listOf(vacation, english))

        verify(exactly = 0) { store.copy(any(), any()) }
    }
}
