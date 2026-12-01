package compass.service

import compass.domain.access.Language
import compass.domain.insights.Gap
import compass.domain.insights.Gaps
import compass.domain.insights.Insights
import compass.domain.insights.Period
import compass.repository.GapRepository
import compass.repository.SituationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/** Admin Insights: anonymous counts of manager situations and the most asked coverage gaps. */
@Service
class InsightsService(private val situations: SituationRepository, private val gaps: GapRepository, private val clock: Clock) {
    /** Insights for one country, or all countries when [country] is null. */
    @Transactional(readOnly = true)
    fun insights(companyId: String, country: String?, period: Period): Insights {
        val today = today()
        val from = Insights.earliestDay(period, today).atStartOfDay(ZoneOffset.UTC).toInstant()
        return Insights.of(situations.find(companyId, country, from), period, today)
    }

    /** The most asked coverage gaps of the period, in one country or (null) all of them, with texts in [language]. */
    @Transactional(readOnly = true)
    fun gaps(companyId: String, country: String?, period: Period, language: Language): List<Gap> {
        val from = Insights.periodStart(period, today()).atStartOfDay(ZoneOffset.UTC).toInstant()
        val questions = gaps.questions(companyId, country, from)
        return Gaps.top(questions, gaps.topics(companyId, questions.map { it.topicId }, language))
    }

    private fun today() = LocalDate.now(clock.withZone(ZoneOffset.UTC))
}
