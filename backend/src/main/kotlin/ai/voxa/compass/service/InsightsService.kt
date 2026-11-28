package ai.voxa.compass.service

import ai.voxa.compass.domain.insights.Insights
import ai.voxa.compass.domain.insights.Period
import ai.voxa.compass.repository.SituationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/** Admin Insights: anonymous counts of manager situations. */
@Service
class InsightsService(private val situations: SituationRepository, private val clock: Clock) {
    /** Insights for one country, or all countries when [country] is null. */
    @Transactional(readOnly = true)
    fun insights(companyId: String, country: String?, period: Period): Insights {
        val today = LocalDate.now(clock.withZone(ZoneOffset.UTC))
        val from = Insights.earliestDay(period, today).atStartOfDay(ZoneOffset.UTC).toInstant()
        return Insights.of(situations.find(companyId, country, from), period, today)
    }
}
