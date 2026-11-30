package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.Scope
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RuleTranslationServiceTest {
    private val translator = mockk<Translator>()
    private val store = mockk<RuleTranslationStore>(relaxed = true)
    private val service = RuleTranslationService(translator, store, parallelism = 4)

    private val vacation = rule("As férias podem ser fracionadas; um dos períodos deve ter no mínimo 14 dias.")
    private val overtime = rule("As horas extras são limitadas a 2 horas por dia para os empregados.")
    private val english = rule("The employee must request time off 14 days in advance.")
    private val unclear = rule("CLT")

    private fun rule(text: String) = Rule("time", Scope("BR"), text, "f.md")

    @AfterEach
    fun close() = service.close()

    @Test
    fun `returns stored translations at once and translates the missing ones in the background, once, stored`() {
        val stored = CountDownLatch(1)
        every { store.find(setOf(vacation.id, overtime.id), Language.EN_US) } returns mapOf(vacation.id to "Vacation can be split.")
        every { translator.translate(overtime.text, Language.EN_US) } returns " Overtime is capped at 2 hours a day. "
        every { store.save(overtime.id, Language.EN_US, any()) } answers { stored.countDown() }

        val translations = service.translate(listOf(vacation, overtime, english, unclear, overtime), Language.EN_US)

        assertEquals(RuleTranslations(mapOf(vacation.id to RuleTranslation("pt", "Vacation can be split.")), setOf(overtime.id)), translations)
        assertTrue(stored.await(2, TimeUnit.SECONDS))
        verify(exactly = 1) { translator.translate(any(), any()) }
        verify { store.save(overtime.id, Language.EN_US, "Overtime is capped at 2 hours a day.") }
    }

    @Test
    fun `the list never waits on a translation`() {
        val release = CountDownLatch(1)
        every { store.find(any(), any()) } returns emptyMap()
        every { translator.translate(any(), any()) } answers { release.await(); "Translated." }

        lateinit var translations: RuleTranslations
        val elapsed = measureTimeMillis { translations = service.translate(listOf(vacation, overtime), Language.EN_US) }

        assertEquals(RuleTranslations(emptyMap(), setOf(vacation.id, overtime.id)), translations)
        assertTrue(elapsed < 500, "took $elapsed ms")
        release.countDown()
    }

    @Test
    fun `rules in the target language need no lookup`() {
        assertEquals(RuleTranslations(emptyMap(), emptySet()), service.translate(listOf(vacation, unclear), Language.PT_BR))
        verify(exactly = 0) { store.find(any(), any()) }
    }

    @Test
    fun `a failed or blank translation is not stored and is tried again on a later request`() {
        val tried = CountDownLatch(2)
        every { store.find(any(), any()) } returns emptyMap()
        every { translator.translate(vacation.text, any()) } answers { tried.countDown(); throw IllegalStateException("throttled") }
        every { translator.translate(overtime.text, any()) } answers { tried.countDown(); "  " }

        service.translate(listOf(vacation, overtime), Language.FR_FR)
        assertTrue(tried.await(2, TimeUnit.SECONDS))
        verify(exactly = 0) { store.save(any(), any(), any()) }

        val retried = CountDownLatch(1)
        every { translator.translate(vacation.text, any()) } answers { retried.countDown(); "Les congés." }
        awaitUntil { service.translate(listOf(vacation), Language.FR_FR); retried.count == 0L }
    }

    @Test
    fun `a store that cannot be read or written still translates`() {
        val translated = CountDownLatch(1)
        every { store.find(any(), any()) } throws IllegalStateException("db down")
        every { store.save(any(), any(), any()) } throws IllegalStateException("db down")
        every { translator.translate(vacation.text, any()) } answers { translated.countDown(); "Vacation can be split." }

        assertEquals(RuleTranslations(emptyMap(), setOf(vacation.id)), service.translate(listOf(vacation), Language.EN_US))
        assertTrue(translated.await(2, TimeUnit.SECONDS))
    }

    @Test
    fun `a rule being translated is not translated twice by concurrent requests`() {
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        every { store.find(any(), any()) } returns emptyMap()
        every { translator.translate(vacation.text, any()) } answers { release.await(); "Vacation can be split." }
        every { store.save(any(), any(), any()) } answers { done.countDown() }

        repeat(3) { service.translate(listOf(vacation), Language.EN_US) }
        release.countDown()

        assertTrue(done.await(2, TimeUnit.SECONDS))
        verify(exactly = 1) { translator.translate(any(), any()) }
    }

    private fun awaitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Condition not met in time" }
            Thread.sleep(20)
        }
    }
}
