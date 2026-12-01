package compass.domain.insights

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

/** Insights periods, ending today. */
enum class Period(val days: Int) {
    P4W(28),
    P12W(84),
    P6M(182),
    P12M(364),
    ;

    /** The chart shows one bar per week of the period, and at least [MIN_CHART_WEEKS]. */
    val chartWeeks: Int get() = maxOf(MIN_CHART_WEEKS, days / DAYS_PER_WEEK)

    private companion object {
        const val MIN_CHART_WEEKS = 8
        const val DAYS_PER_WEEK = 7
    }
}

/** A week of the chart, starting on Monday. Null counts are hidden small groups. */
data class Week(val start: LocalDate, val total: Int?, val outcomes: Map<Outcome, Int?>)

/**
 * Anonymous Insights over a period. Every count is hidden (null) when it comes from fewer than [MIN_GROUP] managers;
 * empty groups show 0. Null counts are rendered as "Fewer than 5".
 */
data class Insights(
    val total: Int?,
    /** Change of the total against the previous period of the same length, in percent. */
    val trendPercent: Int?,
    val outcomes: Map<Outcome, Int?>,
    val weeks: List<Week>,
    val categories: Map<Category, Int?>,
) {
    companion object {
        const val MIN_GROUP = 5

        /** First day the aggregation needs data from: the previous period or the first chart week. */
        fun earliestDay(period: Period, today: LocalDate): LocalDate =
            minOf(periodStart(period, today).minusDays(period.days.toLong()), firstWeek(period, today))

        /** Aggregates [situations] (any range; filtered here) for the period ending [today], in UTC days. */
        fun of(situations: List<Situation>, period: Period, today: LocalDate): Insights {
            val start = periodStart(period, today)
            val previousStart = start.minusDays(period.days.toLong())
            val current = situations.filter { it.day in start..today }
            val previous = situations.filter { it.day >= previousStart && it.day < start }
            return Insights(
                total = shown(current),
                trendPercent = trend(shown(current), shown(previous)),
                outcomes = breakdown(Outcome.entries, current) { it.outcome },
                weeks = weeks(period, today, situations),
                categories = breakdown(Category.entries, current) { it.category },
            )
        }

        /** First day of [period] ending [today]. */
        fun periodStart(period: Period, today: LocalDate): LocalDate = today.minusDays(period.days - 1L)

        private fun firstWeek(period: Period, today: LocalDate) =
            today.with(DayOfWeek.MONDAY).minusWeeks(period.chartWeeks - 1L)

        private fun weeks(period: Period, today: LocalDate, situations: List<Situation>): List<Week> {
            val byWeek = situations.groupBy { it.day.with(DayOfWeek.MONDAY) }
            return (0 until period.chartWeeks).map { index ->
                val start = firstWeek(period, today).plusWeeks(index.toLong())
                val inWeek = byWeek[start].orEmpty()
                Week(start, shown(inWeek), breakdown(Outcome.entries, inWeek) { it.outcome })
            }
        }

        private fun trend(current: Int?, previous: Int?): Int? {
            if (current == null || previous == null || previous == 0) return null
            return ((current - previous) * PERCENT.toDouble() / previous).roundToInt()
        }

        /** Count of a group, or null when it covers 1 to [MIN_GROUP] - 1 managers. */
        private fun shown(group: List<Situation>): Int? {
            val managers = group.mapTo(HashSet()) { it.managerHash }.size
            return if (managers in 1 until MIN_GROUP) null else group.size
        }

        /**
         * Counts per key with small groups hidden. When exactly one group is hidden, the smallest shown group is hidden
         * as well, so the hidden one cannot be derived from the total.
         */
        private fun <K> breakdown(keys: List<K>, situations: List<Situation>, keyOf: (Situation) -> K): Map<K, Int?> {
            val groups = situations.groupBy(keyOf)
            val counts = keys.associateWithTo(LinkedHashMap()) { shown(groups[it].orEmpty()) }
            if (counts.values.count { it == null } == 1) {
                counts.entries.filter { it.value != null }.minByOrNull { it.value!! }?.setValue(null)
            }
            return counts
        }

        private const val PERCENT = 100

        private val Situation.day: LocalDate get() = LocalDate.ofInstant(createdAt, ZoneOffset.UTC)
    }
}
