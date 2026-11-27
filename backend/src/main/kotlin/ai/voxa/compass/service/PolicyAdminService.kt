package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyChanges
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.repository.PolicyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class VersionChanges(val changes: PolicyChanges, val version: PolicyVersion, val live: PolicyVersion?)

/** Admin operations on a company's policy. */
@Service
class PolicyAdminService(
    private val repository: PolicyRepository,
    private val storage: FileStorage,
    private val processing: PolicyFileProcessing,
    private val transaction: TransactionTemplate,
    private val clock: Clock,
) {
    fun policy(companyId: String): Policy = read { repository.load(companyId) }

    fun version(companyId: String, versionId: UUID): PolicyVersion =
        policy(companyId).version(versionId) ?: throw NotFoundException("Version not found")

    fun changes(companyId: String, versionId: UUID, country: String): VersionChanges {
        val policy = policy(companyId)
        val version = policy.version(versionId) ?: throw NotFoundException("Version not found")
        return VersionChanges(policy.changesAgainstLive(country, version), version, policy.liveVersion(country))
    }

    fun upload(companyId: String, uploads: List<Upload>): List<PolicyFile> {
        val files = uploads.map(::newFile)
        change(companyId) { policy ->
            policy.addFiles(files)
            files.zip(uploads).forEach { (file, upload) -> storage.put(companyId, file.id, upload) }
        }
        files.forEach { processing.start(companyId, it.id) }
        return files
    }

    fun replace(companyId: String, fileId: UUID, upload: Upload): PolicyFile {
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

    fun publish(companyId: String, activations: Map<String, Instant?>, publishedBy: String?) =
        change(companyId) { policy ->
            if (policy.draft == null) throw NotFoundException("No draft")
            policy.publish(scheduled(activations), publishedBy)
        }

    fun restore(companyId: String, versionId: UUID, activations: Map<String, Instant?>) = change(companyId) { policy ->
        val version = policy.version(versionId) ?: throw NotFoundException("Version not found")
        policy.restore(version.number, scheduled(activations))
    }

    fun downloadUrl(companyId: String, fileId: UUID): URI {
        val file = policy(companyId).allVersions.flatMap { it.files }.firstOrNull { it.id == fileId }
            ?: throw NotFoundException("File not found")
        return storage.downloadUrl(companyId, file.id, file.name)
    }

    private fun newFile(upload: Upload): PolicyFile {
        val name = SupportedFiles.requireSupported(upload.name)
        return PolicyFile(UUID.randomUUID(), name, upload.sizeBytes, clock.instant())
    }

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
