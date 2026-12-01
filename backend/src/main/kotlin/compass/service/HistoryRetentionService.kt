package compass.service

import compass.repository.GapRepository
import compass.repository.ManagerSituationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration

/**
 * Manager history is kept 12 months after a situation's last activity, and coverage gaps 12 months after the question
 * (past the longest Insights period); Insights keep only anonymous counts.
 */
@Service
class HistoryRetentionService(
    private val situations: ManagerSituationRepository,
    private val gaps: GapRepository,
    private val clock: Clock,
) {
    /** Deletes expired situations with their messages, and expired gaps; returns how many situations. */
    @Transactional
    fun deleteExpired(): Int {
        val cutoff = clock.instant().minus(RETENTION)
        gaps.deleteBefore(cutoff)
        return situations.deleteInactiveBefore(cutoff)
    }

    companion object {
        val RETENTION: Duration = Duration.ofDays(365)
    }
}
