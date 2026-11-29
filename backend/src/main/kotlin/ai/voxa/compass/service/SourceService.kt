package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.SourcePart
import ai.voxa.compass.domain.assist.SourceView
import ai.voxa.compass.domain.policy.CountryState
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.domain.policy.TextLanguage
import ai.voxa.compass.domain.policy.TextScreening
import ai.voxa.compass.domain.situation.LinkSafety
import ai.voxa.compass.repository.PolicyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

data class SourceTranslation(val language: Language, val text: String)

data class SourceDocument(
    val fileId: UUID,
    val fileName: String,
    val title: String,
    /** en, pt or fr, when it can be told. */
    val language: String?,
    val versionNumber: Int,
    val effectiveAt: Instant?,
    val parts: List<SourcePart>,
    val translation: SourceTranslation?,
)

/**
 * The full document behind a source chip, read from the original file. Managers read only files of a version that
 * is live or scheduled in some country; Admins read any version's files (preview). Unsafe links are removed as in
 * answers.
 */
@Service
class SourceService(
    private val managers: ManagerService,
    private val policies: PolicyRepository,
    private val files: FileStorage,
    private val textExtractor: TextExtractor,
    private val translator: Translator,
    private val transaction: TransactionTemplate,
) {
    fun source(caller: Caller, fileId: UUID, section: String?, translate: Boolean): SourceDocument {
        val manager = managers.me(caller.companyId, caller.email)
        val policy = transaction.execute { policies.load(caller.companyId) }!!
        val (version, rollout) = policy.publishedVersions
            .sortedByDescending { it.number }
            .map { it to policy.rolloutOf(it).filter { r -> r.state == CountryState.LIVE || r.state == CountryState.SCHEDULED } }
            .firstOrNull { (version, rollout) -> rollout.isNotEmpty() && version.file(fileId) != null }
            ?: throw NotFoundException("Source not found")
        val effectiveAt = rollout.mapNotNull { it.activatesAt }.minOrNull()
        return document(caller.companyId, version, version.file(fileId)!!, effectiveAt, section, translate.language(manager.language))
    }

    fun adminSource(companyId: String, fileId: UUID, section: String?, translate: Boolean, language: Language?): SourceDocument {
        val version = transaction.execute { policies.load(companyId) }!!.allVersions
            .sortedByDescending { it.number }
            .firstOrNull { it.file(fileId) != null }
            ?: throw NotFoundException("Source not found")
        return document(companyId, version, version.file(fileId)!!, version.publishedAt, section, translate.language(language))
    }

    private fun Boolean.language(language: Language?): Language? = if (this) language ?: Language.EN_US else null

    private fun document(
        companyId: String,
        version: PolicyVersion,
        file: PolicyFile,
        effectiveAt: Instant?,
        section: String?,
        translateTo: Language?,
    ): SourceDocument {
        val raw = textExtractor.extract(file.name, files.read(companyId, file.id)).text
        val text = LinkSafety(file.unsafeLinks).clean(TextScreening.stripHiddenCharacters(raw))
        val parts = SourceView.parts(text, section)
        val translation = translateTo?.let { language ->
            parts.firstOrNull { it.cited }?.let { SourceTranslation(language, translator.translate(it.text, language)) }
        }
        return SourceDocument(
            fileId = file.id,
            fileName = file.name,
            title = TITLE.find(text)?.groupValues?.get(1)?.trim() ?: file.name.substringBeforeLast('.'),
            language = TextLanguage.detect(text),
            versionNumber = version.number,
            effectiveAt = effectiveAt,
            parts = parts,
            translation = translation,
        )
    }

    private companion object {
        val TITLE = Regex("""(?m)^#\s+(.+)$""")
    }
}
