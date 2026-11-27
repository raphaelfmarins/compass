package ai.voxa.compass.domain.policy

import java.time.Clock
import java.time.Instant

data class Activation(val country: String, val version: Int, val activatesAt: Instant)

/** A company's HR policy: one optional draft, published versions and their per-country activations. */
class Policy(val companyId: String, private val clock: Clock) {
    private val versions = mutableListOf<PolicyVersion>()
    private val activations = mutableListOf<Activation>()
    private var currentVersion: PolicyVersion? = null

    val draft: PolicyVersion? get() = versions.firstOrNull { it.status == VersionStatus.DRAFT }

    val publishedVersions: List<PolicyVersion> get() = versions.filter { it.status == VersionStatus.PUBLISHED }

    fun hasPendingRollout(): Boolean = activations.any { it.activatesAt.isAfter(clock.instant()) }

    fun liveVersion(country: String): PolicyVersion? {
        val now = clock.instant()
        return activations
            .filter { it.country == country && !it.activatesAt.isAfter(now) }
            .sortedBy { it.activatesAt }
            .lastOrNull()
            ?.let { activation -> versions.first { it.number == activation.version } }
    }

    fun addFiles(names: List<String>) {
        require(names.isNotEmpty()) { "No files to add" }
        check(!hasPendingRollout()) { "A rollout is in progress" }
        val draft = draft ?: createDraft()
        names.forEach(draft::upload)
    }

    fun removeFile(name: String) = requireDraft().remove(name)

    fun startProcessing(name: String, progress: Int) = requireDraft().updateFile(name) { it.processing(progress) }

    fun markProcessed(name: String, rules: List<Rule>) = requireDraft().updateFile(name) { it.processed(rules) }

    fun markFailed(name: String) = requireDraft().updateFile(name) { it.failed() }

    fun discardDraft() {
        versions.remove(requireDraft())
    }

    fun changesAgainstLive(country: String): PolicyChanges {
        val draftRules = requireDraft().rules.active.filter { it.scope.country == country }
        val liveRules = liveVersion(country)?.rules?.active.orEmpty().filter { it.scope.country == country }
        return PolicyChanges.between(liveRules, draftRules)
    }

    /** Activates the draft now in every country it covers, unless a later date is given for that country. */
    fun publish(scheduled: Map<String, Instant> = emptyMap()) {
        val draft = requireDraft()
        check(draft.isReadyToPublish) { "Every file must be processed before publishing" }
        check(!hasPendingRollout()) { "A rollout is in progress" }
        rollOut(draft, scheduled)
        draft.markPublished()
    }

    /** Rolls out a published version again, cancelling pending activations of the current rollout. */
    fun restore(versionNumber: Int, scheduled: Map<String, Instant> = emptyMap()) {
        val version = requireNotNull(publishedVersions.firstOrNull { it.number == versionNumber }) {
            "Version $versionNumber is not published"
        }
        rollOut(version, scheduled)
    }

    private fun rollOut(version: PolicyVersion, scheduled: Map<String, Instant>) {
        val countries = version.countries
        val now = clock.instant()
        require(countries.isNotEmpty()) { "Version has no rules" }
        require(countries.containsAll(scheduled.keys)) { "Activation dates must target countries covered by the version" }
        require(scheduled.values.none { it.isBefore(now) }) { "Activation dates cannot be in the past" }
        activations.removeIf { it.activatesAt.isAfter(now) }
        countries.forEach { activations.add(Activation(it, version.number, scheduled[it] ?: now)) }
        currentVersion = version
    }

    private fun createDraft(): PolicyVersion {
        val number = (versions.maxOfOrNull { it.number } ?: 0) + 1
        return PolicyVersion(number, currentVersion?.files.orEmpty()).also(versions::add)
    }

    private fun requireDraft(): PolicyVersion = checkNotNull(draft) { "No draft" }
}
