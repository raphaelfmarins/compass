package ai.voxa.compass.domain.insights

import java.time.Instant

/** How a situation ended, from the answer pipeline's route. */
enum class Outcome { SOLVED_BY_MANAGER, BROUGHT_TO_HR, NOT_KNOWN }

/** Situation categories, in the order Insights lists them. */
enum class Category { TIME_OFF, SCHEDULING, SICK_LEAVE_AND_RETURN, PERFORMANCE, CONDUCT_AND_HARASSMENT, PAY, OTHER }

/**
 * One manager situation as Insights sees it, written by the manager answer pipeline. It holds no conversation content:
 * the manager is an opaque hash, used only to count distinct managers per group.
 */
data class Situation(
    val country: String,
    val category: Category,
    val outcome: Outcome,
    val managerHash: String,
    val createdAt: Instant,
)
