package ai.voxa.compass.service

import ai.voxa.compass.repository.ManagerSituationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration

/** Manager history is kept 12 months after a situation's last activity; Insights keep only anonymous counts. */
@Service
class HistoryRetentionService(private val situations: ManagerSituationRepository, private val clock: Clock) {
    /** Deletes expired situations with their messages; returns how many. */
    @Transactional
    fun deleteExpired(): Int = situations.deleteInactiveBefore(clock.instant().minus(RETENTION))

    companion object {
        val RETENTION: Duration = Duration.ofDays(365)
    }
}
