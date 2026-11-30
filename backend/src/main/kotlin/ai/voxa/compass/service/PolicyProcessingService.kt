package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.Scope
import ai.voxa.compass.repository.PolicyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

data class ExtractedRule(
    val topic: String,
    val country: String,
    val contractType: String?,
    val text: String,
    val section: String?,
)

/** Entry points for the processing workers to report on a draft file. */
@Service
class PolicyProcessingService(private val repository: PolicyRepository) {
    /** Fails with [NotFoundException] when the file left the draft. */
    @Transactional(readOnly = true)
    fun draftFile(fileId: UUID): PolicyFile {
        val companyId = repository.companyOfFile(fileId) ?: throw NotFoundException("File not found")
        return repository.load(companyId).draft?.file(fileId) ?: throw NotFoundException("File not found in the draft")
    }

    @Transactional
    fun reportProgress(fileId: UUID, progress: Int) = updateDraftFile(fileId) { policy, name ->
        policy.startProcessing(name, progress)
    }

    @Transactional
    fun complete(fileId: UUID, rules: List<ExtractedRule>) = updateDraftFile(fileId) { policy, name ->
        policy.markProcessed(
            name,
            rules.map { Rule(it.topic, Scope(it.country, it.contractType), it.text, name, it.section) },
        )
    }

    @Transactional
    fun fail(fileId: UUID, reason: FailureReason) = updateDraftFile(fileId) { policy, name ->
        policy.markFailed(name, reason)
    }

    @Transactional
    fun block(fileId: UUID, reason: BlockReason) = updateDraftFile(fileId) { policy, name ->
        policy.markBlocked(name, reason)
    }

    @Transactional
    fun recordUnsafeLinks(fileId: UUID, links: List<String>) = updateDraftFile(fileId) { policy, name ->
        policy.recordUnsafeLinks(name, links)
    }

    /** Fails with [NotFoundException] when the file left the draft, so the worker can stop. */
    private fun updateDraftFile(fileId: UUID, change: (Policy, String) -> Unit) {
        val companyId = repository.companyOfFile(fileId) ?: throw NotFoundException("File not found")
        val policy = repository.loadForUpdate(companyId)
        val file = policy.draft?.file(fileId) ?: throw NotFoundException("File not found in the draft")
        change(policy, file.name)
        repository.save(policy)
    }
}
