package compass.service

import compass.domain.access.Language
import compass.domain.insights.GapQuestion
import compass.domain.insights.Gaps
import compass.domain.insights.Situation
import compass.repository.CompanyLock
import compass.repository.GapRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Records coverage gaps for Insights: a "not covered" situation gets a generic topic (model), grouped with a similar
 * topic of the company (embeddings) or created with its advice. It runs after the reply, so the manager never waits.
 */
@Service
class GapService(
    private val namer: GapTopicNamer,
    private val advisor: GapAdvisor,
    private val embeddings: Embeddings,
    private val gaps: GapRepository,
    private val lock: CompanyLock,
    private val transaction: TransactionTemplate,
    private val clock: Clock,
    @Qualifier("applicationTaskExecutor") private val executor: Executor,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * Records the gap of [situation] (its Insights row, same [situationId]) on another thread, once per situation.
     * [questions] are the manager's messages with names replaced; they are never stored. A failure loses this gap and
     * logs ids only.
     */
    fun recordLater(situationId: UUID, companyId: String, situation: Situation, questions: List<String>) {
        try {
            executor.execute {
                try {
                    record(situationId, companyId, situation, questions)
                } catch (e: Exception) {
                    failed(situationId, companyId, e)
                }
            }
        } catch (e: Exception) {
            // E.g. the executor no longer takes tasks while the app shuts down: the reply is already stored.
            failed(situationId, companyId, e)
        }
    }

    /** The situation was answered from the policy after all: it is no longer a gap. */
    fun forget(situationId: UUID) = gaps.delete(situationId)

    private fun failed(situationId: UUID, companyId: String, e: Exception) =
        log.error("event=coverage_gap_failed situation={} company={} error={}", situationId, companyId, e.javaClass.simpleName)

    private fun record(situationId: UUID, companyId: String, situation: Situation, questions: List<String>) {
        if (gaps.hasQuestion(situationId)) return
        val title = Gaps.topicTitle(namer.name(questions, situation.category))
        check(title.isNotEmpty()) { "The model returned no topic" }
        val embedding = embeddings.documents(listOf(title)).single()
        val topicId = similarTopic(companyId, embedding) ?: newTopic(companyId, title, situation, embedding)
        gaps.record(situationId, companyId, GapQuestion(topicId, situation.country, situation.category, situation.managerHash, situation.createdAt))
    }

    private fun similarTopic(companyId: String, embedding: FloatArray): UUID? =
        gaps.nearestTopic(companyId, embedding)?.takeIf { Gaps.sameTopic(it.similarity) }?.id

    /**
     * Writes the texts in every UI language outside any transaction (the English title stays the one that was
     * embedded), then creates the topic under the company's lock, unless a similar question created one meanwhile (two
     * at once would otherwise split their count between two topics).
     */
    private fun newTopic(companyId: String, title: String, situation: Situation, embedding: FloatArray): UUID {
        val advice = advisor.advise(title, situation.category)
        val texts = advice.byLanguage + (Language.EN_US to advice.enUs.copy(title = title))
        return transaction.execute {
            lock.acquire(TOPICS_LOCK, companyId)
            similarTopic(companyId, embedding) ?: UUID.randomUUID().also { gaps.createTopic(companyId, it, texts, embedding, clock.instant()) }
        }!!
    }

    private companion object {
        const val TOPICS_LOCK = "gap-topics"
    }
}
