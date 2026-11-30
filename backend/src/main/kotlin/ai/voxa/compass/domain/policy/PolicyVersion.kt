package ai.voxa.compass.domain.policy

import java.time.Instant
import java.util.UUID

enum class VersionStatus { DRAFT, PUBLISHED }

class PolicyVersion internal constructor(
    val id: UUID,
    val number: Int,
    val createdAt: Instant,
    files: List<PolicyFile>,
    status: VersionStatus = VersionStatus.DRAFT,
    publishedAt: Instant? = null,
    publishedBy: String? = null,
    versionRules: List<Rule> = emptyList(),
) {
    var status = status
        private set
    var publishedAt = publishedAt
        private set

    /** Display name of the Admin who published the version. */
    var publishedBy = publishedBy
        private set

    private val uploads = files.toMutableList()
    private val ownRules = versionRules.toMutableList()

    /** Files in upload order, oldest first. */
    val files: List<PolicyFile> get() = uploads.toList()

    /** Rules that belong to the version rather than to a file: kept from the previous version or set by an Admin. */
    val versionRules: List<Rule> get() = ownRules.toList()

    val progress: Int get() = if (uploads.isEmpty()) 0 else uploads.sumOf { it.progress } / uploads.size

    val isReadyToPublish: Boolean get() = uploads.isNotEmpty() && uploads.all { it.status == FileStatus.PROCESSED }

    /** Every file is done processing, whatever the outcome. */
    val isSettled: Boolean get() = uploads.isNotEmpty() && uploads.all { it.isSettled }

    val hasBlockedFiles: Boolean get() = uploads.any { it.status == FileStatus.BLOCKED }

    val rules: RuleSet get() = RuleSet.from(uploads, ownRules)

    val countries: Set<String> get() = rules.active.flatMap { it.scope.countries }.toSet()

    fun file(id: UUID): PolicyFile? = uploads.firstOrNull { it.id == id }

    internal fun upload(file: PolicyFile) {
        uploads.removeIf { it.name == file.name }
        uploads.add(file)
    }

    internal fun remove(name: String) {
        require(uploads.removeIf { it.name == name }) { "Unknown file $name" }
    }

    internal fun updateFile(name: String, change: (PolicyFile) -> PolicyFile) {
        val index = uploads.indexOfFirst { it.name == name }
        require(index >= 0) { "Unknown file $name" }
        uploads[index] = change(uploads[index])
    }

    internal fun addVersionRules(rules: List<Rule>) {
        ownRules.addAll(rules)
    }

    internal fun markPublished(at: Instant, by: String?) {
        status = VersionStatus.PUBLISHED
        publishedAt = at
        publishedBy = by
    }
}
