package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.RuleTopic
import ai.voxa.compass.domain.policy.Scope
import ai.voxa.compass.repository.PolicyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** A rule as the rule-extraction prompt returns it; [topic] is a [RuleTopic] code. */
data class ExtractedRule(
    val topic: String?,
    val subject: String = "",
    val countries: List<String> = emptyList(),
    val contractType: String?,
    val text: String,
    val section: String?,
) {
    fun toRule(sourceFile: String): Rule =
        Rule(subject, Scope(countries, contractType), text, sourceFile, section, topic = RuleTopic.fromCode(topic))

    companion object {
        private val COUNTRIES = setOf("BR", "FR", "US")

        /**
         * Keeps rules with text for supported countries, normalising their fields: an unknown topic becomes Other, and
         * copies of one rule for different countries become one rule for all of them, so a global rule is stored once.
         */
        fun accepted(rules: List<ExtractedRule>): List<ExtractedRule> = rules
            .map {
                it.copy(
                    topic = RuleTopic.fromCode(it.topic).name,
                    subject = it.subject.trim(),
                    countries = it.countries.map { country -> country.trim().uppercase() }.filter(COUNTRIES::contains),
                    contractType = it.contractType?.trim()?.takeIf(String::isNotEmpty),
                    text = it.text.trim(),
                    section = it.section?.trim()?.takeIf(String::isNotEmpty),
                )
            }
            .filter { it.countries.isNotEmpty() && it.text.isNotEmpty() }
            .groupBy { it.copy(countries = emptyList()) }
            .map { (rule, copies) -> rule.copy(countries = copies.flatMap { it.countries }.distinct().sorted()) }
    }
}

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
        store(fileId, rules, translations, Policy::markProcessed)

    /** Like [complete], but the file stays processing until [markIndexed], so it reaches 100% only once its rules are indexed. */
    @Transactional
    fun storeToIndex(fileId: UUID, rules: List<ExtractedRule>, translations: List<Map<Language, String>> = emptyList()) =
        store(fileId, rules, translations, Policy::storeRulesToIndex)

    @Transactional
    fun markIndexed(fileId: UUID) = updateDraftFile(fileId) { policy, name -> policy.markIndexed(name) }

    private fun store(
        fileId: UUID,
        rules: List<ExtractedRule>,
        translations: List<Map<Language, String>>,
        save: (Policy, String, List<Rule>) -> Unit,
    ) = updateDraftFile(fileId) { policy, name ->
        val stored = rules.map { it.toRule(name) }
        save(policy, name, stored)
        stored.zip(translations).forEach { (rule, byLanguage) ->
            byLanguage.forEach { (language, text) -> translationStore.save(rule.id, language, text) }
        }
    }

    /** The companies with a policy, for the rule translation backfill. */
    @Transactional(readOnly = true)
    fun companyIds(): List<String> = repository.companyIds()

    /** Every rule of every version of the company's policy, each once. */
    @Transactional(readOnly = true)
    fun allRules(companyId: String): List<Rule> = repository.load(companyId).allRules()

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
