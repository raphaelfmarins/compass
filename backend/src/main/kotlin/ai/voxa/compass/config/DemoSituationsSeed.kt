package ai.voxa.compass.config

import ai.voxa.compass.domain.insights.Category
import ai.voxa.compass.domain.insights.Outcome
import ai.voxa.compass.domain.insights.Situation
import ai.voxa.compass.repository.SituationRepository
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import java.security.MessageDigest
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random

/** Local runs only (`SPRING_PROFILES_ACTIVE=demo-data`, set in docker-compose.yml); never active in AWS. */
const val DEMO_DATA_PROFILE = "demo-data"

/** Company id of the fictional customer (Varanda Retail Group), as the auth service's demo users carry it. */
const val DEMO_COMPANY_ID = "varanda"

/** Seeds synthetic situations for the demo company so Insights has something to show before the manager chat exists. */
@Configuration
@Profile(DEMO_DATA_PROFILE)
class DemoSituationsSeed {
    @Bean
    fun seedDemoSituations(situations: SituationRepository, clock: Clock) = ApplicationRunner {
        if (!situations.hasAny(DEMO_COMPANY_ID)) {
            situations.saveAll(DEMO_COMPANY_ID, DemoSituations.generate(clock.instant(), Random(SEED)))
        }
    }

    private companion object {
        const val SEED = 42
    }
}

/** Two years of synthetic, growing weekly demand across Brazil, France and the US. */
object DemoSituations {
    const val WEEKS = 104
    private const val BASE_PER_WEEK = 30
    private const val GROWTH_PER_WEEK = 0.8
    private const val NOISE = 8
    private val MANAGERS = mapOf("BR" to 30, "FR" to 10, "US" to 20)
    private val COUNTRY_WEIGHTS = mapOf("BR" to 56, "FR" to 14, "US" to 30)
    private val CATEGORY_WEIGHTS = mapOf(
        Category.TIME_OFF to 128,
        Category.SCHEDULING to 91,
        Category.SICK_LEAVE_AND_RETURN to 57,
        Category.PERFORMANCE to 45,
        Category.CONDUCT_AND_HARASSMENT to 33,
        Category.PAY to 29,
        Category.OTHER to 29,
    )
    private val OUTCOME_WEIGHTS = mapOf(Outcome.SOLVED_BY_MANAGER to 64, Outcome.BROUGHT_TO_HR to 28, Outcome.NOT_KNOWN to 8)

    fun generate(now: Instant, random: Random): List<Situation> {
        val thisWeek = LocalDate.ofInstant(now, ZoneOffset.UTC).with(DayOfWeek.MONDAY)
        return (0 until WEEKS).flatMap { index ->
            val weekStart = thisWeek.minusWeeks((WEEKS - 1 - index).toLong()).atStartOfDay(ZoneOffset.UTC).toInstant()
            val count = (BASE_PER_WEEK + GROWTH_PER_WEEK * index).toInt() + random.nextInt(-NOISE, NOISE + 1)
            (0 until count).map { situation(weekStart, random) }.filter { it.createdAt < now }
        }
    }

    private fun situation(weekStart: Instant, random: Random): Situation {
        val country = random.pick(COUNTRY_WEIGHTS)
        return Situation(
            country = country,
            category = random.pick(CATEGORY_WEIGHTS),
            outcome = random.pick(OUTCOME_WEIGHTS),
            managerHash = sha256("demo-manager-$country-${random.nextInt(MANAGERS.getValue(country))}"),
            createdAt = weekStart + Duration.ofSeconds(random.nextLong(Duration.ofDays(7).seconds)),
        )
    }

    private fun <T> Random.pick(weights: Map<T, Int>): T {
        var roll = nextInt(weights.values.sum())
        for ((value, weight) in weights) {
            if (roll < weight) return value
            roll -= weight
        }
        error("Weights must be positive")
    }

    private fun sha256(value: String) =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
