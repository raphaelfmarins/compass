package ai.voxa.compass.service

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.domain.policy.PolicySections
import ai.voxa.compass.domain.policy.Section
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/**
 * The steps that turn an uploaded policy file into rules, run one by one by the processing workflow.
 * Steps hand document text to each other through [ProcessingStorage] keys, never through the workflow.
 */
@Service
@Profile(WORKER_PROFILE)
class PolicyFilePipeline(
    private val files: FileStorage,
    private val results: ProcessingStorage,
    private val textExtractor: TextExtractor,
    private val ruleExtractor: RuleExtractor,
    private val processing: PolicyProcessingService,
    private val json: JsonMapper,
) {
    /** Reads the original, extracts its text and stores it split into sections. Returns the sections key. */
    fun extractSections(companyId: String, fileId: UUID): String {
        val file = processing.draftFile(fileId)
        val content = files.read(companyId, fileId)
        processing.reportProgress(fileId, Progress.READ)
        val sections = PolicySections.split(textExtractor.extract(file.name, content))
        if (sections.isEmpty()) throw UnprocessableFileException("The file has no readable text")
        processing.reportProgress(fileId, Progress.EXTRACTED)
        return results.putResult(companyId, fileId, SECTIONS_RESULT, json.writeValueAsBytes(sections))
    }

    /** Extracts rules chunk by chunk, calling [afterChunk] after each one. Returns the rules key. */
    fun extractRules(companyId: String, fileId: UUID, sectionsKey: String, afterChunk: () -> Unit = {}): String {
        val sections = json.readValue(results.getResult(sectionsKey), object : TypeReference<List<Section>>() {})
        val rules = PolicySections.chunks(sections, MAX_CHUNK_CHARS).flatMap { chunk ->
            ruleExtractor.extract(chunk).also { afterChunk() }
        }
        val key = results.putResult(companyId, fileId, RULES_RESULT, json.writeValueAsBytes(accepted(rules)))
        processing.reportProgress(fileId, Progress.RULES)
        return key
    }

    /** Stores the rules on the draft file, which marks it processed (100%). */
    fun storeRules(fileId: UUID, rulesKey: String) {
        val rules = json.readValue(results.getResult(rulesKey), object : TypeReference<List<ExtractedRule>>() {})
        processing.complete(fileId, rules)
    }

    fun fail(fileId: UUID, error: String) = processing.fail(fileId, error)

    fun discardResults(companyId: String, fileId: UUID) = results.deleteResults(companyId, fileId)

    /** Keeps rules for supported countries with a topic and text, normalising their fields. */
    private fun accepted(rules: List<ExtractedRule>): List<ExtractedRule> = rules
        .map {
            it.copy(
                topic = it.topic.trim(),
                country = it.country.trim().uppercase(),
                contractType = it.contractType?.trim()?.takeIf(String::isNotEmpty),
                text = it.text.trim(),
                section = it.section?.trim()?.takeIf(String::isNotEmpty),
            )
        }
        .filter { it.country in COUNTRIES && it.topic.isNotEmpty() && it.text.isNotEmpty() }
        .distinct()

    object Progress {
        const val READ = 10
        const val EXTRACTED = 40
        const val RULES = 90
    }

    private companion object {
        val COUNTRIES = setOf("BR", "FR", "US")
        const val MAX_CHUNK_CHARS = 20_000
        const val SECTIONS_RESULT = "sections.json"
        const val RULES_RESULT = "rules.json"
    }
}
