package ai.voxa.compass.domain.policy

import java.time.Instant
import java.util.UUID

enum class FileStatus { QUEUED, PROCESSING, PROCESSED, FAILED, BLOCKED }

/** A security finding that makes a file unusable; it blocks publishing until the file is removed or replaced. */
data class BlockReason(val kind: Kind, val page: Int? = null) {
    enum class Kind { MALWARE, HIDDEN_INSTRUCTIONS }

    init {
        require(page == null || page > 0) { "Pages start at 1" }
    }

    val message: String
        get() = when (kind) {
            Kind.MALWARE -> "Malware detected"
            Kind.HIDDEN_INSTRUCTIONS -> page?.let { "Hidden instructions found on page $it" } ?: "Hidden instructions found"
        }

    /** The original is deleted when it carries malware. */
    val deletesOriginal: Boolean get() = kind == Kind.MALWARE

    companion object {
        val MALWARE = BlockReason(Kind.MALWARE)
    }
}

/**
 * An uploaded original file. The same upload can belong to several versions.
 * [unsafeLinks] failed the reputation check: they are kept so that answers never recommend them.
 */
data class PolicyFile(
    val id: UUID,
    val name: String,
    val sizeBytes: Long,
    val uploadedAt: Instant,
    val status: FileStatus = FileStatus.QUEUED,
    val progress: Int = 0,
    val rules: List<Rule> = emptyList(),
    val error: String? = null,
    val blockReason: BlockReason? = null,
    val unsafeLinks: List<String> = emptyList(),
) {
    init {
        require(progress in 0..100) { "Progress must be between 0 and 100" }
    }

    /** Neither waiting for nor in processing. */
    val isSettled: Boolean get() = status != FileStatus.QUEUED && status != FileStatus.PROCESSING

    fun processing(progress: Int) = copy(status = FileStatus.PROCESSING, progress = progress, error = null)

    fun processed(rules: List<Rule>): PolicyFile {
        require(rules.all { it.sourceFile == name && it.origin == RuleOrigin.FILE }) { "Rules must come from $name" }
        return copy(status = FileStatus.PROCESSED, progress = 100, rules = rules, error = null)
    }

    fun failed(error: String) = copy(status = FileStatus.FAILED, error = error)

    fun blocked(reason: BlockReason) =
        copy(status = FileStatus.BLOCKED, progress = 100, rules = emptyList(), error = null, blockReason = reason)

    fun withUnsafeLinks(links: List<String>) = copy(unsafeLinks = links.distinct())
}
