package ai.voxa.compass.domain.policy

import java.time.Instant
import java.util.UUID

enum class FileStatus { QUEUED, PROCESSING, PROCESSED, FAILED, BLOCKED }

/** Why a file could not be processed; replacing the file tries again. */
enum class FailureReason {
    /** The file is corrupt or its format cannot be read. */
    UNREADABLE,

    /** The file has no text, e.g. a scanned image. */
    NO_TEXT,

    /** The malware scanner could not scan the file. */
    UNSCANNABLE,

    /** The malware scan did not finish in time. */
    SCAN_TIMEOUT,

    /** Processing could not start or kept failing. */
    PROCESSING_FAILED,
    ;

    companion object {
        /** Text stored or sent before failure codes existed reads as [PROCESSING_FAILED]. */
        fun fromCode(code: String): FailureReason = entries.find { it.name == code } ?: PROCESSING_FAILED
    }
}

/** A security finding that makes a file unusable; it blocks publishing until the file is removed or replaced. */
data class BlockReason(val kind: Kind, val page: Int? = null) {
    enum class Kind { MALWARE, HIDDEN_INSTRUCTIONS }

    init {
        require(page == null || page > 0) { "Pages start at 1" }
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
    val failureReason: FailureReason? = null,
    val blockReason: BlockReason? = null,
    val unsafeLinks: List<String> = emptyList(),
) {
    init {
        require(progress in 0..100) { "Progress must be between 0 and 100" }
    }

    /** Neither waiting for nor in processing. */
    val isSettled: Boolean get() = status != FileStatus.QUEUED && status != FileStatus.PROCESSING

    fun processing(progress: Int) = copy(status = FileStatus.PROCESSING, progress = progress, failureReason = null)

    fun processed(rules: List<Rule>): PolicyFile = withRules(rules).copy(status = FileStatus.PROCESSED, progress = 100)

    /** The rules are stored but not indexed yet: the file stays processing and its rules do not count until then. */
    fun indexing(rules: List<Rule>): PolicyFile = withRules(rules).copy(status = FileStatus.PROCESSING, progress = INDEXING_PROGRESS)

    private fun withRules(rules: List<Rule>): PolicyFile {
        require(rules.all { it.sourceFile == name && it.origin == RuleOrigin.FILE }) { "Rules must come from $name" }
        return copy(rules = rules, failureReason = null)
    }

    fun failed(reason: FailureReason) = copy(status = FileStatus.FAILED, failureReason = reason)

    fun blocked(reason: BlockReason) =
        copy(status = FileStatus.BLOCKED, progress = 100, rules = emptyList(), failureReason = null, blockReason = reason)

    fun withUnsafeLinks(links: List<String>) = copy(unsafeLinks = links.distinct())

    companion object {
        /** A file whose rules are being indexed; it reaches 100% once they are. */
        const val INDEXING_PROGRESS = 99
    }
}
