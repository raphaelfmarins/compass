package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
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
class PolicyProcessingService(private val repository: PolicyRepository, private val translationStore: RuleTranslationStore) {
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

    /** Marks the file processed with its rules; [translations] (in rule order, when there are any) are stored with them. */
    @Transactional
    fun complete(fileId: UUID, rules: List<ExtractedRule>, translations: List<Map<Language, String>> = emptyList()) =
        updateDraftFile(fileId) { policy, name ->
            val stored = rules.map { Rule(it.topic, Scope(it.country, it.contractType), it.text, name, it.section) }
            policy.markProcessed(name, stored)
            stored.zip(translations).forEach { (rule, byLanguage) ->
                byLanguage.forEach { (language, text) -> translationStore.save(rule.id, language, text) }
            }
        }

    /** The companies with a policy, for the rule translation backfill. */
    @Transactional(readOnly = true)
    fun companyIds(): List<String> = repository.companyIds()

    /** Every rule of every version of the company's policy, each once. */
    @Transactional(readOnly = true)
    fun allRules(companyId: String): List<Rule> = repository.load(companyId).allVersions
        .flatMap { version -> version.files.flatMap { it.rules } + version.versionRules }
        .distinctBy { it.id }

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
