package ai.voxa.compass.domain.policy

enum class VersionStatus { DRAFT, PUBLISHED }

class PolicyVersion internal constructor(val number: Int, files: List<PolicyFile>) {
    var status = VersionStatus.DRAFT
        private set

    private val uploads = files.toMutableList()

    /** Files in upload order, oldest first. */
    val files: List<PolicyFile> get() = uploads.toList()

    val progress: Int get() = if (uploads.isEmpty()) 0 else uploads.sumOf { it.progress } / uploads.size

    val isReadyToPublish: Boolean get() = uploads.isNotEmpty() && uploads.all { it.status == FileStatus.PROCESSED }

    val rules: RuleSet get() = RuleSet.from(uploads)

    val countries: Set<String> get() = rules.active.map { it.scope.country }.toSet()

    internal fun upload(name: String) {
        uploads.removeIf { it.name == name }
        uploads.add(PolicyFile(name))
    }

    internal fun remove(name: String) {
        require(uploads.removeIf { it.name == name }) { "Unknown file $name" }
    }

    internal fun updateFile(name: String, change: (PolicyFile) -> PolicyFile) {
        val index = uploads.indexOfFirst { it.name == name }
        require(index >= 0) { "Unknown file $name" }
        uploads[index] = change(uploads[index])
    }

    internal fun markPublished() {
        status = VersionStatus.PUBLISHED
    }
}
