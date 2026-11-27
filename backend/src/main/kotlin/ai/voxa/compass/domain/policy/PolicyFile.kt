package ai.voxa.compass.domain.policy

enum class FileStatus { QUEUED, PROCESSING, PROCESSED, FAILED }

data class PolicyFile(
    val name: String,
    val status: FileStatus = FileStatus.QUEUED,
    val progress: Int = 0,
    val rules: List<Rule> = emptyList(),
) {
    init {
        require(progress in 0..100) { "Progress must be between 0 and 100" }
    }

    fun processing(progress: Int) = copy(status = FileStatus.PROCESSING, progress = progress)

    fun processed(rules: List<Rule>): PolicyFile {
        require(rules.all { it.sourceFile == name }) { "Rules must come from $name" }
        return copy(status = FileStatus.PROCESSED, progress = 100, rules = rules)
    }

    fun failed() = copy(status = FileStatus.FAILED)
}
