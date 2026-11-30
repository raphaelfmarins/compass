package ai.voxa.compass.domain.situation

import ai.voxa.compass.domain.StateConflict
import ai.voxa.compass.domain.checkState
import ai.voxa.compass.domain.insights.Category
import ai.voxa.compass.domain.insights.Outcome
import java.time.Instant
import java.util.UUID

enum class SituationStatus { OPEN, DONE }

/** How the manager says a situation ended. */
enum class SituationOutcome { HANDLED_MYSELF, ALIGNED_WITH_HR, HR_TOOK_OVER, NO_OUTCOME }

enum class Rating { GOOD, BAD, NONE }

sealed interface Message {
    val id: UUID
    val createdAt: Instant
}

data class ManagerMessage(override val id: UUID, val text: String, override val createdAt: Instant) : Message

data class AssistantMessage(
    override val id: UUID,
    val reply: Reply,
    override val createdAt: Instant,
    val rating: Rating = Rating.NONE,
    val reported: Boolean = false,
) : Message

/** What lists and search show of a situation. */
data class SituationSummary(
    val id: UUID,
    val title: String,
    val route: Route?,
    val status: SituationStatus,
    val outcome: SituationOutcome?,
    val pinned: Boolean,
    val context: SituationContext,
    val createdAt: Instant,
    val lastActivityAt: Instant,
)

/** A manager's situation: one conversation, visible only to the manager who started it ([ownerHash]). */
class ManagerSituation(
    val id: UUID,
    val companyId: String,
    val ownerHash: String,
    val createdAt: Instant,
    title: String,
    messages: List<Message> = emptyList(),
    pinned: Boolean = false,
    status: SituationStatus = SituationStatus.OPEN,
    outcome: SituationOutcome? = null,
    context: SituationContext = SituationContext(),
    category: Category? = null,
    lastActivityAt: Instant = createdAt,
) {
    var title = title
        private set
    var pinned = pinned
        private set
    var status = status
        private set
    var outcome = outcome
        private set
    var context = context
        private set
    var category = category
        private set
    var lastActivityAt = lastActivityAt
        private set

    private val thread = messages.toMutableList()

    val messages: List<Message> get() = thread.toList()

    /** The route of the latest answer; null until Compass has answered. */
    val route: Route? get() = latestAnswer?.route

    private val latestAnswer: Reply?
        get() = thread.filterIsInstance<AssistantMessage>().lastOrNull { it.reply.kind == ReplyKind.ANSWER }?.reply

    /** Insights count a situation once it has an answer. */
    val answered: Boolean get() = latestAnswer != null

    /** The Insights outcome: what the manager said when done, otherwise what the latest answer's route implies. */
    val insightsOutcome: Outcome?
        get() {
            val answer = latestAnswer ?: return null
            return when (outcome) {
                SituationOutcome.HANDLED_MYSELF -> Outcome.SOLVED_BY_MANAGER
                SituationOutcome.ALIGNED_WITH_HR, SituationOutcome.HR_TOOK_OVER -> Outcome.BROUGHT_TO_HR
                SituationOutcome.NO_OUTCOME, null -> when {
                    answer.notCovered -> Outcome.NOT_KNOWN
                    answer.route == Route.SELF_SERVICE -> Outcome.SOLVED_BY_MANAGER
                    else -> Outcome.BROUGHT_TO_HR
                }
            }
        }

    val summary: SituationSummary
        get() = SituationSummary(id, title, route, status, outcome, pinned, context, createdAt, lastActivityAt)

    fun rename(newTitle: String) {
        val trimmed = newTitle.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= MAX_TITLE_LENGTH) { "The title must have 1 to $MAX_TITLE_LENGTH characters" }
        title = trimmed
    }

    fun pin(pinned: Boolean) {
        this.pinned = pinned
    }

    fun markDone(outcome: SituationOutcome, now: Instant) {
        checkState(status == SituationStatus.OPEN, StateConflict.Code.SITUATION_DONE) { "The situation is already done" }
        status = SituationStatus.DONE
        this.outcome = outcome
        lastActivityAt = now
    }

    fun reopen(now: Instant) {
        checkState(status == SituationStatus.DONE, StateConflict.Code.SITUATION_OPEN) { "The situation is open" }
        status = SituationStatus.OPEN
        outcome = null
        lastActivityAt = now
    }

    /**
     * Adds a manager message and the reply to it; a new message reopens a done situation. Small talk (thanks, a
     * greeting) changes nothing about the situation: status, context and category stay as they were. A situation that
     * began with small talk takes the title of its first real exchange.
     */
    fun addExchange(question: ManagerMessage, answer: AssistantMessage, update: SituationUpdate) {
        val smallTalk = answer.reply.kind == ReplyKind.SMALL_TALK
        if (!smallTalk) {
            if (status == SituationStatus.DONE) reopen(answer.createdAt)
            if (onlySmallTalk && thread.isNotEmpty()) update.title?.trim()?.take(MAX_TITLE_LENGTH)?.takeIf { it.isNotEmpty() }?.let(::rename)
            context = context.updatedWith(update.context)
            update.category?.let { category = it }
        }
        thread += question
        thread += answer
        lastActivityAt = answer.createdAt
    }

    private val onlySmallTalk: Boolean
        get() = thread.filterIsInstance<AssistantMessage>().all { it.reply.kind == ReplyKind.SMALL_TALK }

    fun rate(messageId: UUID, rating: Rating) = updateAnswer(messageId) { it.copy(rating = rating) }

    fun report(messageId: UUID) = updateAnswer(messageId) { it.copy(reported = true) }

    private fun updateAnswer(messageId: UUID, change: (AssistantMessage) -> AssistantMessage) {
        val index = thread.indexOfFirst { it.id == messageId && it is AssistantMessage }
        require(index >= 0) { "Unknown reply $messageId" }
        thread[index] = change(thread[index] as AssistantMessage)
    }

    companion object {
        const val MAX_TITLE_LENGTH = 120

        /** A new situation titled from its first message; the pipeline's title replaces it once known. */
        fun start(id: UUID, companyId: String, ownerHash: String, title: String, now: Instant) =
            ManagerSituation(id, companyId, ownerHash, now, title.trim().take(MAX_TITLE_LENGTH).ifEmpty { "Situation" })
    }
}

/** What the pipeline learnt about the situation from one exchange; [title] names it while it has no real exchange yet. */
data class SituationUpdate(val context: SituationContext = SituationContext(), val category: Category? = null, val title: String? = null)
