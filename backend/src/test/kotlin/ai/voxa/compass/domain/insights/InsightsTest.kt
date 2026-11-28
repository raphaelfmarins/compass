package ai.voxa.compass.domain.insights

import ai.voxa.compass.domain.insights.Category.OTHER
import ai.voxa.compass.domain.insights.Category.PAY
import ai.voxa.compass.domain.insights.Category.SCHEDULING
import ai.voxa.compass.domain.insights.Category.TIME_OFF
import ai.voxa.compass.domain.insights.Outcome.BROUGHT_TO_HR
import ai.voxa.compass.domain.insights.Outcome.NOT_KNOWN
import ai.voxa.compass.domain.insights.Outcome.SOLVED_BY_MANAGER
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InsightsTest {
    /** A Thursday. */
    private val today = LocalDate.parse("2026-11-26")

    private fun situation(
        manager: Int,
        daysAgo: Long = 0,
        category: Category = TIME_OFF,
        outcome: Outcome = SOLVED_BY_MANAGER,
    ) = Situation("BR", category, outcome, "manager-$manager", today.minusDays(daysAgo).atTime(12, 0).toInstant(ZoneOffset.UTC))

    /** One situation from each of [managers] distinct managers. */
    private fun fromManagers(
        managers: Int,
        daysAgo: Long = 0,
        category: Category = TIME_OFF,
        outcome: Outcome = SOLVED_BY_MANAGER,
        firstManager: Int = 0,
    ) = (firstManager until firstManager + managers).map { situation(it, daysAgo, category, outcome) }

    private fun insights(situations: List<Situation>, period: Period = Period.P4W) = Insights.of(situations, period, today)

    @Nested
    inner class Totals {
        @Test
        fun `counts situations and outcomes within the period`() {
            val situations = fromManagers(6, outcome = SOLVED_BY_MANAGER) +
                fromManagers(5, outcome = BROUGHT_TO_HR) +
                fromManagers(5, outcome = NOT_KNOWN)

            val result = insights(situations)

            assertEquals(16, result.total)
            assertEquals(mapOf(SOLVED_BY_MANAGER to 6, BROUGHT_TO_HR to 5, NOT_KNOWN to 5), result.outcomes)
        }

        @Test
        fun `the period ends today and covers its number of days`() {
            val inside = fromManagers(5, daysAgo = 27)
            val before = fromManagers(5, daysAgo = 28)

            assertEquals(5, insights(inside + before).total)
            assertEquals(10, insights(inside + before, Period.P12W).total)
        }

        @Test
        fun `periods have fixed lengths in days`() {
            assertEquals(listOf(28, 84, 182, 364), Period.entries.map { it.days })
        }

        @Test
        fun `empty data shows zeros`() {
            val result = insights(emptyList())

            assertEquals(0, result.total)
            assertEquals(mapOf(SOLVED_BY_MANAGER to 0, BROUGHT_TO_HR to 0, NOT_KNOWN to 0), result.outcomes)
            assertNull(result.trendPercent)
        }
    }

    @Nested
    inner class SmallGroups {
        @Test
        fun `a group from fewer than 5 managers is hidden`() {
            val result = insights(fromManagers(4))

            assertNull(result.total)
        }

        @Test
        fun `groups count managers, not situations`() {
            val oneManagerManyTimes = (0 until 10).map { situation(manager = 1) }

            assertNull(insights(oneManagerManyTimes).total)
        }

        @Test
        fun `when one group is hidden the next smallest is hidden too, so it cannot be derived from the total`() {
            val situations = fromManagers(9, outcome = SOLVED_BY_MANAGER) +
                fromManagers(6, outcome = BROUGHT_TO_HR) +
                fromManagers(2, outcome = NOT_KNOWN)

            val result = insights(situations)

            assertEquals(17, result.total)
            assertEquals(mapOf(SOLVED_BY_MANAGER to 9, BROUGHT_TO_HR to null, NOT_KNOWN to null), result.outcomes)
        }

        @Test
        fun `two hidden groups need no extra hiding`() {
            val situations = fromManagers(9, outcome = SOLVED_BY_MANAGER) +
                fromManagers(3, outcome = BROUGHT_TO_HR) +
                fromManagers(2, outcome = NOT_KNOWN)

            assertEquals(
                mapOf(SOLVED_BY_MANAGER to 9, BROUGHT_TO_HR to null, NOT_KNOWN to null),
                insights(situations).outcomes,
            )
        }
    }

    @Nested
    inner class Trend {
        @Test
        fun `compares with the previous period of the same length`() {
            val current = fromManagers(15, daysAgo = 3)
            val previous = fromManagers(10, daysAgo = 30)

            assertEquals(50, insights(current + previous).trendPercent)
        }

        @Test
        fun `rounds to the nearest percent and can be negative`() {
            val current = fromManagers(5, daysAgo = 3)
            val previous = fromManagers(6, daysAgo = 30)

            assertEquals(-17, insights(current + previous).trendPercent)
        }

        @Test
        fun `is absent when either period is a small group or there was nothing before`() {
            assertNull(insights(fromManagers(5) + fromManagers(4, daysAgo = 30)).trendPercent)
            assertNull(insights(fromManagers(4) + fromManagers(5, daysAgo = 30)).trendPercent)
            assertNull(insights(fromManagers(5)).trendPercent)
        }
    }

    @Nested
    inner class Weeks {
        @Test
        fun `shows at least 8 weeks, oldest first, ending with the current week`() {
            val result = insights(emptyList())

            assertEquals(8, result.weeks.size)
            assertEquals(LocalDate.parse("2026-11-23"), result.weeks.last().start)
            assertEquals(LocalDate.parse("2026-10-05"), result.weeks.first().start)
        }

        @Test
        fun `longer periods show one bar per week`() {
            assertEquals(12, insights(emptyList(), Period.P12W).weeks.size)
            assertEquals(26, insights(emptyList(), Period.P6M).weeks.size)
            assertEquals(52, insights(emptyList(), Period.P12M).weeks.size)
        }

        @Test
        fun `counts each week by outcome and hides small groups`() {
            val lastWeek = fromManagers(5, daysAgo = 7, outcome = SOLVED_BY_MANAGER) +
                fromManagers(5, daysAgo = 7, outcome = BROUGHT_TO_HR, firstManager = 10) +
                fromManagers(5, daysAgo = 7, outcome = NOT_KNOWN, firstManager = 20)
            val thisWeek = fromManagers(3)

            val weeks = insights(lastWeek + thisWeek).weeks

            assertEquals(Week(LocalDate.parse("2026-11-16"), 15, mapOf(SOLVED_BY_MANAGER to 5, BROUGHT_TO_HR to 5, NOT_KNOWN to 5)), weeks[6])
            assertNull(weeks[7].total)
            assertEquals(0, weeks[0].total)
        }
    }

    @Nested
    inner class Categories {
        @Test
        fun `lists every category in a fixed order`() {
            val situations = fromManagers(7, category = SCHEDULING) +
                fromManagers(6, category = TIME_OFF) +
                fromManagers(5, category = PAY) +
                fromManagers(5, category = OTHER)

            val result = insights(situations)

            assertEquals(Category.entries, result.categories.keys.toList())
            assertEquals(6, result.categories[TIME_OFF])
            assertEquals(7, result.categories[SCHEDULING])
            assertEquals(0, result.categories[Category.PERFORMANCE])
        }

        @Test
        fun `a small category is hidden with the next smallest`() {
            val situations = fromManagers(7, category = SCHEDULING) +
                fromManagers(6, category = TIME_OFF) +
                fromManagers(2, category = PAY)

            val result = insights(situations)

            assertNull(result.categories[PAY])
            assertNull(result.categories[Category.SICK_LEAVE_AND_RETURN], "first of the empty categories")
            assertEquals(0, result.categories[Category.PERFORMANCE])
            assertEquals(6, result.categories[TIME_OFF])
        }
    }
}
