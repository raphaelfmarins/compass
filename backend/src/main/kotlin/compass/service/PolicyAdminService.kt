package compass.service

import compass.domain.policy.FileInspection
import compass.domain.policy.GapFix
import compass.domain.policy.Policy
import compass.domain.policy.PolicyChanges
import compass.domain.policy.PolicyFile
import compass.domain.policy.PolicyVersion
import compass.domain.policy.RejectionReason
import compass.repository.PolicyRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.util.UUID

/** A version's changes against the version live in each country. */
data class VersionChanges(val byCountry: Map<String, PolicyChanges>, val version: PolicyVersion, val live: Map<String, PolicyVersion?>)

data class RejectedUpload(val name: String, val reason: RejectionReason)

data class UploadResult(val accepted: List<PolicyFile>, val rejected: List<RejectedUpload>)

/** Admin operations on a company's policy. */
@Service
class PolicyAdminService(
    private val repository: PolicyRepository,
    private val storage: FileStorage,
    private val processing: PolicyFileProcessing,
    private val findings: SecurityFindings,
    private val transaction: TransactionTemplate,
    private val clock: Clock,
    private val publishing: PolicyPublishing,
    private val translations: RuleTranslationService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun policy(companyId: String): Policy = read { repository.load(companyId) }

    fun version(companyId: String, versionId: UUID): PolicyVersion =
        policy(companyId).version(versionId) ?: throw NotFoundException("Version not found")

    fun changes(companyId: String, versionId: UUID, countries: List<String>): VersionChanges {
        val policy = policy(companyId)
        val version = policy.version(versionId) ?: throw NotFoundException("Version not found")
        return VersionChanges(
            byCountry = countries.associateWith { policy.changesAgainstLive(it, version) },
            version = version,
            live = countries.associateWith(policy::liveVersion),
        )
    }

    /** Checks every file first; only accepted files are stored and join the draft. */
    fun upload(companyId: String, uploads: List<Upload>): UploadResult {
        val checked = uploads.map { upload -> upload to inspect(companyId, upload) }
        val accepted = checked.filter { it.second == null }.map { it.first }
        val rejected = checked.mapNotNull { (upload, reason) -> reason?.let { RejectedUpload(FileInspection.fileName(upload.name), it) } }
        if (accepted.isEmpty()) return UploadResult(emptyList(), rejected)

        val files = accepted.map(::newFile)
        change(companyId) { policy ->
            policy.addFiles(files)
            files.zip(accepted).forEach { (file, upload) -> storage.put(companyId, file.id, upload) }
        }
        files.forEach { processing.start(companyId, it.id) }
        return UploadResult(files, rejected)
    }

    fun replace(companyId: String, fileId: UUID, upload: Upload): PolicyFile {
        inspect(companyId, upload)?.let { throw FileRejectedException(it) }
        val file = newFile(upload)
        change(companyId) { policy ->
            policy.replaceFile(draftFile(policy, fileId).name, file)
            storage.put(companyId, file.id, upload)
        }
        processing.start(companyId, file.id)
        return file
    }

    fun remove(companyId: String, fileId: UUID) = change(companyId) { policy ->
        policy.removeFile(draftFile(policy, fileId).name)
    }

    fun discardDraft(companyId: String) = change(companyId) { policy ->
        if (policy.draft == null) throw NotFoundException("No draft")
        policy.discardDraft()
    }

    /**
     * Checks and records the publish, then starts the publish workflow, which indexes the rules still missing an
     * embedding (rules kept or set at publish, files processed before indexing) and activates the draft. Returns the
     * publishing draft. When the workflow cannot start, the request is dropped so the Admin can try again.
     */
    fun publish(companyId: String, activations: Map<String, Instant?>, publishedBy: String?, gapFix: GapFix? = null): PolicyVersion {
        lateinit var draft: PolicyVersion
        change(companyId) { policy ->
            val before = (policy.draft ?: throw NotFoundException("No draft")).versionRules.map { it.id }.toSet()
            draft = policy.requestPublish(scheduled(activations), publishedBy, gapFix)
            translations.copyToCopies(draft.versionRules.filter { it.id !in before }, policy.allRules())
        }
        try {
            publishing.start(companyId, draft.id)
        } catch (e: RuntimeException) {
            log.error("event=policy_publish_start_failed version={} error={}", draft.id, e.javaClass.simpleName)
            change(companyId, Policy::cancelPublish)
            throw PublishUnavailableException(e)
        }
        return draft
    }

    /** Replaces the draft the Admin saw with a copy of a previous version; returns the policy holding the new draft. */
    fun restore(companyId: String, versionId: UUID, replacing: UUID?): Policy {
        lateinit var restored: Policy
        change(companyId) { policy ->
            val version = policy.version(versionId) ?: throw NotFoundException("Version not found")
            policy.restore(version.number, replacing)
            restored = policy
        }
        return restored
    }

    fun downloadUrl(companyId: String, fileId: UUID): URI {
        val file = policy(companyId).allVersions.flatMap { it.files }.firstOrNull { it.id == fileId }
            ?: throw NotFoundException("File not found")
        if (file.blockReason?.deletesOriginal == true) throw NotFoundException("The original was deleted because it carries malware")
        return storage.downloadUrl(companyId, file.id, file.name)
    }

    /** Runs the file checks on the upload; a rejection is recorded for audit, without the content. */
    private fun inspect(companyId: String, upload: Upload): RejectionReason? {
        val name = FileInspection.fileName(upload.name)
        val content = upload.content().use { it.readNBytes((FileInspection.MAX_SIZE_BYTES + 1).toInt()) }
        val reason = FileInspection.inspect(name, upload.sizeBytes, content) ?: return null
        findings.record(SecurityFinding(companyId, null, name, FindingKind.REJECTED, reason = reason.name))
        return reason
    }

    private fun newFile(upload: Upload): PolicyFile =
        PolicyFile(UUID.randomUUID(), FileInspection.fileName(upload.name), upload.sizeBytes, clock.instant())

    private fun draftFile(policy: Policy, fileId: UUID): PolicyFile =
        policy.draft?.file(fileId) ?: throw NotFoundException("File not found in the draft")

    private fun scheduled(activations: Map<String, Instant?>): Map<String, Instant> =
        activations.mapNotNull { (country, activatesAt) -> activatesAt?.let { country to it } }.toMap()

    private fun <T : Any> read(block: () -> T): T = transaction.execute { block() }!!

    /** Applies a change under the company lock, then deletes originals no version uses any more. */
    private fun change(companyId: String, block: (Policy) -> Unit) {
        val orphans = transaction.execute {
            val policy = repository.loadForUpdate(companyId)
            block(policy)
            repository.save(policy)
        }!!
        storage.delete(companyId, orphans)
    }
}
