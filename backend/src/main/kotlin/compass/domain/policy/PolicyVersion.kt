package compass.domain.policy

import java.time.Instant
import java.util.UUID

enum class VersionStatus { DRAFT, PUBLISHED }

/**
 * A publish of the draft that is waiting for its rules to be indexed: [scheduled] activation dates per country (now
 * when absent), the Admin who asked and how far indexing got, in percent.
 */
data class PublishRequest(val requestedAt: Instant, val requestedBy: String?, val scheduled: Map<String, Instant>, val progress: Int = 0) {
    init {
        require(progress in 0..100) { "Progress must be between 0 and 100" }
    }
}

class PolicyVersion internal constructor(
    val id: UUID,
    val number: Int,
    val createdAt: Instant,
    files: List<PolicyFile>,
    status: VersionStatus = VersionStatus.DRAFT,
    publishedAt: Instant? = null,
    publishedBy: String? = null,
    versionRules: List<Rule> = emptyList(),
    publishRequest: PublishRequest? = null,
) {
    var status = status
        private set
    var publishedAt = publishedAt
        private set

    /** Display name of the Admin who published the version. */
    var publishedBy = publishedBy
        private set

    var publishRequest = publishRequest
        private set

    val isPublishing: Boolean get() = publishRequest != null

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

    /** Computed once per change of the files or own rules: reads (every rule's replacement, changes) reuse it. */
    private var ruleSet: RuleSet? = null

    /** Only processed files count: a file's rules wait until they are indexed. */
    val rules: RuleSet
        get() = ruleSet ?: RuleSet.from(uploads.filter { it.status == FileStatus.PROCESSED }, ownRules).also { ruleSet = it }

    val countries: Set<String> get() = rules.active.flatMap { it.scope.countries }.toSet()

    fun file(id: UUID): PolicyFile? = uploads.firstOrNull { it.id == id }

    internal fun upload(file: PolicyFile) {
        uploads.removeIf { it.name == file.name }
        uploads.add(file)
        ruleSet = null
    }

    internal fun remove(name: String) {
        require(uploads.removeIf { it.name == name }) { "Unknown file $name" }
        ruleSet = null
    }

    internal fun updateFile(name: String, change: (PolicyFile) -> PolicyFile) {
        val index = uploads.indexOfFirst { it.name == name }
        require(index >= 0) { "Unknown file $name" }
        uploads[index] = change(uploads[index])
        ruleSet = null
    }

    internal fun addVersionRules(rules: List<Rule>) {
        ownRules.addAll(rules)
        ruleSet = null
    }

    internal fun requestPublish(request: PublishRequest?) {
        publishRequest = request
    }

    internal fun markPublished(at: Instant, by: String?) {
        status = VersionStatus.PUBLISHED
        publishedAt = at
        publishedBy = by
        publishRequest = null
    }
}
