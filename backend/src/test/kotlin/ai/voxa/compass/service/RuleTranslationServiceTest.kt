package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.Scope
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RuleTranslationServiceTest {
    private val translator = mockk<Translator>()
    private val store = mockk<RuleTranslationStore>(relaxed = true)
    private val service = RuleTranslationService(translator, store, parallelism = 4, timeout = Duration.ofSeconds(2))

    private val vacation = rule("As férias podem ser fracionadas; um dos períodos deve ter no mínimo 14 dias.")
    private val overtime = rule("As horas extras são limitadas a 2 horas por dia para os empregados.")
    private val english = rule("The employee must request time off 14 days in advance.")
    private val unclear = rule("CLT")

    private fun rule(text: String) = Rule("time", Scope("BR"), text, "f.md")

    @AfterEach
    fun close() = service.close()

    @Test
    fun `translates only rules in another language, cached ones from the store, new ones once and stored`() {
        every { store.find(setOf(vacation.id, overtime.id), Language.EN_US) } returns mapOf(vacation.id to "Vacation can be split.")
        every { translator.translate(overtime.text, Language.EN_US) } returns " Overtime is capped at 2 hours a day. "

        val translations = service.translate(listOf(vacation, overtime, english, unclear, overtime), Language.EN_US)

        assertEquals(
            mapOf(
                vacation.id to RuleTranslation("pt", "Vacation can be split."),
                overtime.id to RuleTranslation("pt", "Overtime is capped at 2 hours a day."),
            ),
            translations,
        )
        verify(exactly = 1) { translator.translate(any(), any()) }
        verify { store.save(overtime.id, Language.EN_US, "Overtime is capped at 2 hours a day.") }
    }

    @Test
    fun `rules in the target language need no lookup`() {
        assertEquals(emptyMap(), service.translate(listOf(vacation, unclear), Language.PT_BR))
        verify(exactly = 0) { store.find(any(), any()) }
    }

    @Test
    fun `a failed or blank translation leaves the rule out and is not stored`() {
        every { store.find(any(), any()) } returns emptyMap()
        every { translator.translate(vacation.text, any()) } throws IllegalStateException("throttled")
        every { translator.translate(overtime.text, any()) } returns "  "

        assertEquals(emptyMap(), service.translate(listOf(vacation, overtime), Language.FR_FR))
        verify(exactly = 0) { store.save(any(), any(), any()) }
    }

    @Test
    fun `a store that cannot be read or written still translates`() {
        every { store.find(any(), any()) } throws IllegalStateException("db down")
        every { store.save(any(), any(), any()) } throws IllegalStateException("db down")
        every { translator.translate(vacation.text, any()) } returns "Vacation can be split."

        assertEquals(mapOf(vacation.id to RuleTranslation("pt", "Vacation can be split.")), service.translate(listOf(vacation), Language.EN_US))
    }

    @Test
    fun `translations past the deadline are left out of the list and stored when they finish`() {
        val quick = RuleTranslationService(translator, store, parallelism = 2, timeout = Duration.ofMillis(100))
        val release = CountDownLatch(1)
        val stored = CountDownLatch(1)
        every { store.find(any(), any()) } returns emptyMap()
        every { translator.translate(vacation.text, any()) } returns "Vacation can be split."
        every { translator.translate(overtime.text, any()) } answers { release.await(); "Overtime is capped." }
        every { store.save(overtime.id, any(), any()) } answers { stored.countDown() }

        val translations = quick.translate(listOf(vacation, overtime), Language.EN_US)

        assertEquals(setOf(vacation.id), translations.keys)
        release.countDown()
        assertTrue(stored.await(2, TimeUnit.SECONDS))
        quick.close()
    }

    @Test
    fun `a rule being translated is not translated twice`() {
        val release = CountDownLatch(1)
        every { store.find(any(), any()) } returns emptyMap()
        every { translator.translate(vacation.text, any()) } answers { release.await(); "Vacation can be split." }
        val first = Thread.ofVirtual().start { service.translate(listOf(vacation), Language.EN_US) }
        Thread.sleep(100)
        val second = Thread.ofVirtual().start { service.translate(listOf(vacation), Language.EN_US) }
        Thread.sleep(100)
        release.countDown()
        first.join()
        second.join()

        verify(exactly = 1) { translator.translate(any(), any()) }
    }
}
