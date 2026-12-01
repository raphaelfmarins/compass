package compass.domain.insights

import java.time.Instant
import java.util.UUID

/**
 * A generic topic of questions no policy covers (e.g. "Leave for blood donation"), with its diagnosis, impact and
 * suggested action, written once when the topic is created. It never holds names, dates or case details.
 */
data class GapTopic(val id: UUID, val title: String, val diagnosis: String, val impact: String, val suggestedAction: String)

/** A situation Compass could not answer from the policy, as Insights keep it: no conversation content. */
data class GapQuestion(val topicId: UUID, val country: String, val category: Category, val managerHash: String, val createdAt: Instant)

/** A topic as the Insights panel shows it: [count] questions, filed under their most frequent [category]. */
data class Gap(val topic: GapTopic, val category: Category, val count: Int)

object Gaps {
    /** Cosine similarity from which a new question's topic joins an existing one. To calibrate on real topics. */
    const val SIMILARITY_THRESHOLD = 0.85

    const val MAX_SHOWN = 3

    const val MAX_TITLE_LENGTH = 80

    fun sameTopic(similarity: Double): Boolean = similarity >= SIMILARITY_THRESHOLD

    /** The model's topic as a title: its first line, without quotes or a final period, at most [MAX_TITLE_LENGTH]. */
    fun topicTitle(text: String): String =
        text.trim().lineSequence().first().trim().trim('"', '\'').removeSuffix(".").trim().take(MAX_TITLE_LENGTH)

    /**
     * The [MAX_SHOWN] most asked topics among [questions] (already limited to a period and country). Ties go by topic
     * id, so Admins in every language see the same topics.
     * A topic shows only when its questions come from at least [Insights.MIN_GROUP] distinct managers.
     */
    fun top(questions: List<GapQuestion>, topics: List<GapTopic>): List<Gap> {
        val byId = topics.associateBy { it.id }
        return questions.groupBy { it.topicId }
            .mapNotNull { (topicId, asked) ->
                val topic = byId[topicId] ?: return@mapNotNull null
                if (asked.mapTo(HashSet()) { it.managerHash }.size < Insights.MIN_GROUP) return@mapNotNull null
                Gap(topic, mostFrequent(asked), asked.size)
            }
            .sortedWith(compareByDescending<Gap> { it.count }.thenBy { it.topic.id })
            .take(MAX_SHOWN)
    }

    private fun mostFrequent(questions: List<GapQuestion>): Category =
        questions.groupingBy { it.category }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<Category, Int>> { it.value }.thenBy { it.key }).first().key
}
