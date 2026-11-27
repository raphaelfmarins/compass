package ai.voxa.compass.domain.policy

import java.time.Instant
import java.util.UUID

enum class FileStatus { QUEUED, PROCESSING, PROCESSED, FAILED }

/** An uploaded original file. The same upload can belong to several versions. */
data class PolicyFile(
    val id: UUID,
    val name: String,
    val sizeBytes: Long,
    val uploadedAt: Instant,
    val status: FileStatus = FileStatus.QUEUED,
    val progress: Int = 0,
    val rules: List<Rule> = emptyList(),
    val error: String? = null,
) {
    init {
        require(progress in 0..100) { "Progress must be between 0 and 100" }
    }

    fun processing(progress: Int) = copy(status = FileStatus.PROCESSING, progress = progress, error = null)

    fun processed(rules: List<Rule>): PolicyFile {
        require(rules.all { it.sourceFile == name }) { "Rules must come from $name" }
        return copy(status = FileStatus.PROCESSED, progress = 100, rules = rules, error = null)
    }

    fun failed(error: String) = copy(status = FileStatus.FAILED, error = error)
}
