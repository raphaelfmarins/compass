package compass.controller

import compass.domain.access.Language
import compass.domain.insights.Category
import compass.domain.insights.Outcome
import compass.domain.insights.Period
import compass.service.InsightsService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.time.temporal.IsoFields

/** Null counts are hidden small groups and are left out of the JSON. */
data class InsightsDto(
    val period: Period,
    val country: Country?,
    val total: Int?,
    val trendPercent: Int?,
    val outcomes: OutcomeCountsDto,
    val weeks: List<WeekDto>,
    val categories: List<CategoryCountDto>,
    val gaps: List<GapDto>,
)

data class OutcomeCountsDto(val solvedByManagers: Int?, val broughtToHr: Int?, val notKnown: Int?)

data class WeekDto(val week: String, val total: Int?, val outcomes: OutcomeCountsDto)

data class CategoryCountDto(val category: Category, val count: Int?)

data class GapDto(
    val title: String,
    val category: Category,
    val count: Int,
    val diagnosis: String,
    val impact: String,
    val suggestedAction: String,
)

@RestController
@RequestMapping("/api/admin/insights")
class InsightsAdminController(private val service: InsightsService) {
    @GetMapping
    fun insights(
        @CompanyId companyId: String,
        @RequestParam(required = false) country: Country?,
        @RequestParam(defaultValue = "P4W") period: Period,
        /** The Admin's UI language for the gap texts; English when a topic has none in it. */
        @RequestParam(defaultValue = "en-US") language: String,
    ): InsightsDto {
        val insights = service.insights(companyId, country?.name, period)
        return InsightsDto(
            period = period,
            country = country,
            total = insights.total,
            trendPercent = insights.trendPercent,
            outcomes = insights.outcomes.toDto(),
            weeks = insights.weeks.map { WeekDto(isoWeek(it.start), it.total, it.outcomes.toDto()) },
            categories = insights.categories.map { (category, count) -> CategoryCountDto(category, count) },
            gaps = service.gaps(companyId, country?.name, period, Language.fromTag(language)).map {
                GapDto(it.topic.title, it.category, it.count, it.topic.diagnosis, it.topic.impact, it.topic.suggestedAction)
            },
        )
    }

    private fun Map<Outcome, Int?>.toDto() =
        OutcomeCountsDto(this[Outcome.SOLVED_BY_MANAGER], this[Outcome.BROUGHT_TO_HR], this[Outcome.NOT_KNOWN])

    private fun isoWeek(start: LocalDate) =
        "%d-W%02d".format(start.get(IsoFields.WEEK_BASED_YEAR), start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
}
