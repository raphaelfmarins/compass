package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.repository.PolicyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/**
 * The steps of the publish workflow: index the publishing draft's rules that miss an embedding, then activate it.
 * Both fail with [NotFoundException] once [versionId] is no longer being published (done, or cancelled), so a
 * second run of the workflow does nothing.
 */
@Service
class PolicyPublishService(
    private val repository: PolicyRepository,
    private val indexing: RuleIndexing,
    private val transaction: TransactionTemplate,
) {
    /**
     * Indexes in batches, calling [afterBatch] after each one. Progress is the share of the draft's rules with an
     * embedding, so a retry never moves it back; it stays below 100 until the draft is live.
     */
    fun indexMissingRules(companyId: String, versionId: UUID, afterBatch: () -> Unit = {}) {
        val rules = transaction.execute { publishingDraft(repository.load(companyId), versionId).rules.active }!!
        var reported = -1
        indexing.index(rules) { indexed, total ->
            afterBatch()
            val percent = indexed * MAX_INDEXING_PROGRESS / total
            if (percent > reported) {
                update(companyId, versionId) { it.reportPublishProgress(percent) }
                reported = percent
            }
        }
    }

    fun complete(companyId: String, versionId: UUID) = update(companyId, versionId, Policy::completePublish)

    private fun update(companyId: String, versionId: UUID, change: (Policy) -> Unit) = transaction.executeWithoutResult {
        val policy = repository.loadForUpdate(companyId)
        publishingDraft(policy, versionId)
        change(policy)
        repository.save(policy)
    }

    private fun publishingDraft(policy: Policy, versionId: UUID): PolicyVersion =
        policy.draft?.takeIf { it.id == versionId && it.isPublishing } ?: throw NotFoundException("Version $versionId is not being published")

    private companion object {
        const val MAX_INDEXING_PROGRESS = 99
    }
}
