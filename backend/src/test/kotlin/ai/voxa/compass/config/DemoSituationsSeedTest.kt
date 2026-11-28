package ai.voxa.compass.config

import ai.voxa.compass.repository.SituationRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.boot.DefaultApplicationArguments
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.test.assertTrue

class DemoSituationsSeedTest {
    private val now = Instant.parse("2026-11-26T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val repository = mockk<SituationRepository>(relaxed = true)
    private val runner = DemoSituationsSeed().seedDemoSituations(repository, clock)

    @Test
    fun `seeds the demo company once`() {
        every { repository.hasAny(DEMO_COMPANY_ID) } returns false
        runner.run(DefaultApplicationArguments())
        verify { repository.saveAll(DEMO_COMPANY_ID, match { it.isNotEmpty() }) }

        every { repository.hasAny(DEMO_COMPANY_ID) } returns true
        runner.run(DefaultApplicationArguments())
        verify(exactly = 1) { repository.saveAll(any(), any()) }
    }

    @Test
    fun `generates two years of past situations from hashed synthetic managers`() {
        val situations = DemoSituations.generate(now, Random(1))

        assertTrue(situations.all { it.createdAt < now && it.createdAt > now.minusSeconds(DemoSituations.WEEKS * 7L * 86_400) })
        assertTrue(situations.all { it.country in setOf("BR", "FR", "US") && it.managerHash.matches(Regex("[0-9a-f]{64}")) })
        assertTrue(situations.size > 5000)
    }
}
