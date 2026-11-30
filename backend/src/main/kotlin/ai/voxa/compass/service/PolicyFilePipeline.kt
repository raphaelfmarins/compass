package ai.voxa.compass.service

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.domain.policy.PolicySections
import ai.voxa.compass.domain.policy.Section
import ai.voxa.compass.domain.policy.TextScreening
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/**
 * The steps that turn an uploaded policy file into rules, run one by one by the processing workflow:
 * malware scan, text, screening (hidden instructions, links), sections, rules, rule translations, rule embeddings.
 * Steps hand document text to each other through [ProcessingStorage] keys, never through the workflow.
 */
@Service
@Profile(WORKER_PROFILE)
class PolicyFilePipeline(
    private val files: FileStorage,
    private val results: ProcessingStorage,
    private val textExtractor: TextExtractor,
    private val ruleExtractor: RuleExtractor,
    private val malwareScan: MalwareScan,
    private val injectionDetector: InjectionDetector,
    private val linkReputation: LinkReputation,
    private val findings: SecurityFindings,
    private val processing: PolicyProcessingService,
    private val json: JsonMapper,
    private val indexing: RuleIndexing,
    private val ruleTranslations: RuleTranslationService,
) {
    /** The malware scan status of the original; stops when the file left the draft. */
    fun malwareScanStatus(companyId: String, fileId: UUID): ScanStatus {
        processing.draftFile(fileId)
        return malwareScan.status(companyId, fileId)
    }

    /** Reads the original and stores its text by page, without hidden characters. Returns the text key. */
    fun extractText(companyId: String, fileId: UUID): String {
        val file = processing.draftFile(fileId)
        val content = files.read(companyId, fileId)
        processing.reportProgress(fileId, Progress.READ)
        val extracted = textExtractor.extract(file.name, content)
        val text = extracted.copy(pages = extracted.pages.map(TextScreening::stripHiddenCharacters))
        if (text.pages.all { it.isBlank() }) throw UnprocessableFileException(FailureReason.NO_TEXT)
        return results.putResult(companyId, fileId, TEXT_RESULT, json.writeValueAsBytes(text))
    }

    /**
     * Looks for hidden instructions page by page, calling [afterCheck] after each model check, and returns the
     * reason to block the file, if any. Otherwise records the links that must not be recommended.
     */
    fun screenText(companyId: String, fileId: UUID, textKey: String, afterCheck: () -> Unit = {}): BlockReason? {
        val text = json.readValue(results.getResult(textKey), ExtractedText::class.java)
        text.pages.forEachIndexed { index, page ->
            page.chunked(MAX_SCREENED_CHARS).forEach { chunk ->
                val found = chunk.isNotBlank() && injectionDetector.containsInjection(chunk)
                afterCheck()
                if (found) return BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS, (index + 1).takeIf { text.paged })
            }
        }
        val unsafe = linkReputation.unsafe(TextScreening.links(text.text)).toList()
        if (unsafe.isNotEmpty()) {
            val file = processing.draftFile(fileId)
            processing.recordUnsafeLinks(fileId, unsafe)
            findings.record(SecurityFinding(companyId, fileId, file.name, FindingKind.UNSAFE_LINKS, linkCount = unsafe.size))
        }
        processing.reportProgress(fileId, Progress.SCREENED)
        return null
    }

    /** Splits the screened text into sections and stores them. Returns the sections key. */
    fun extractSections(companyId: String, fileId: UUID, textKey: String): String {
        val text = json.readValue(results.getResult(textKey), ExtractedText::class.java)
        val sections = PolicySections.split(text.text)
        if (sections.isEmpty()) throw UnprocessableFileException(FailureReason.NO_TEXT)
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

    /**
     * Translates the extracted rules into the other UI languages, calling [afterCall] after each model call, and
     * stores the translations in rule order. Returns the translations key.
     */
    fun translateRules(companyId: String, fileId: UUID, rulesKey: String, afterCall: () -> Unit = {}): String {
        val rules = json.readValue(results.getResult(rulesKey), object : TypeReference<List<ExtractedRule>>() {})
        var reported = Progress.RULES
        val translations = ruleTranslations.translate(rules.map { it.text }) { done, total ->
            afterCall()
            val progress = Progress.RULES + (Progress.TRANSLATED - Progress.RULES) * done / total
            if (progress > reported) processing.reportProgress(fileId, progress).also { reported = progress }
        }
        return results.putResult(companyId, fileId, TRANSLATIONS_RESULT, json.writeValueAsBytes(translations))
    }

    /** Stores the rules, with their translations when there are any, on the draft file, which marks it processed (100%). */
    fun storeRules(fileId: UUID, rulesKey: String, translationsKey: String? = null) {
        val rules = json.readValue(results.getResult(rulesKey), object : TypeReference<List<ExtractedRule>>() {})
        val translations = translationsKey?.let {
            json.readValue(results.getResult(it), object : TypeReference<List<Map<Language, String>>>() {})
        }
        processing.complete(fileId, rules, translations.orEmpty())
    }

    /** Indexes the processed file's rules for retrieval; returns how many were indexed. */
    fun indexRules(fileId: UUID): Int = indexing.index(processing.draftFile(fileId).rules)

    /** Blocks the file, records the finding for audit and deletes the original when it carries malware. */
    fun block(companyId: String, fileId: UUID, reason: BlockReason) {
        val file = processing.draftFile(fileId)
        processing.block(fileId, reason)
        val kind = if (reason.kind == BlockReason.Kind.MALWARE) FindingKind.MALWARE else FindingKind.HIDDEN_INSTRUCTIONS
        findings.record(SecurityFinding(companyId, fileId, file.name, kind, page = reason.page))
        if (reason.deletesOriginal) files.purge(companyId, fileId)
    }

    fun fail(fileId: UUID, reason: FailureReason) = processing.fail(fileId, reason)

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
        const val SCREENED = 25
        const val EXTRACTED = 40
        const val RULES = 90
        const val TRANSLATED = 99
    }

    private companion object {
        val COUNTRIES = setOf("BR", "FR", "US")
        const val MAX_CHUNK_CHARS = 20_000

        /** Below the ApplyGuardrail default of 25 text units (1,000 characters each) per second. */
        const val MAX_SCREENED_CHARS = 10_000
        const val TEXT_RESULT = "text.json"
        const val SECTIONS_RESULT = "sections.json"
        const val RULES_RESULT = "rules.json"
        const val TRANSLATIONS_RESULT = "translations.json"
    }
}
