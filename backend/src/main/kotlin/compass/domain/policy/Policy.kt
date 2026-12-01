package compass.domain.policy

import compass.domain.StateConflict
import compass.domain.checkState
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class Activation(val country: String, val version: Int, val activatesAt: Instant)

enum class CountryState { LIVE, SCHEDULED, SUPERSEDED, NOT_PUBLISHED }

data class CountryRollout(val country: String, val state: CountryState, val activatesAt: Instant? = null)

/** How a version shows in the timeline. */
enum class VersionState { DRAFT, LIVE, ROLLING_OUT, PREVIOUS }

/** A company's policy: one optional draft, published versions and their per-country activations. */
class Policy(val companyId: String, private val clock: Clock) {
    private val versions = mutableListOf<PolicyVersion>()
    private val rollout = mutableListOf<Activation>()
    private var currentVersion: PolicyVersion? = null

    val draft: PolicyVersion? get() = versions.firstOrNull { it.status == VersionStatus.DRAFT }

    val publishedVersions: List<PolicyVersion> get() = versions.filter { it.status == VersionStatus.PUBLISHED }

    /** Every version, oldest first. */
    val allVersions: List<PolicyVersion> get() = versions.sortedBy { it.number }

    val activations: List<Activation> get() = rollout.toList()

    /** Every rule of every version, files' and the versions' own, each once. */
    fun allRules(): List<Rule> = allVersions
        .flatMap { version -> version.files.flatMap { it.rules } + version.versionRules }
        .distinctBy { it.id }

    /** The version of the latest rollout; the next draft starts from its files. */
    val currentVersionNumber: Int? get() = currentVersion?.number

    fun version(id: UUID): PolicyVersion? = versions.firstOrNull { it.id == id }

    fun hasPendingRollout(): Boolean = rollout.any { it.activatesAt.isAfter(clock.instant()) }

    fun liveVersion(country: String): PolicyVersion? = liveActivation(country)
        ?.let { activation -> versions.first { it.number == activation.version } }

    fun addFiles(files: List<PolicyFile>) {
        require(files.isNotEmpty()) { "No files to add" }
        checkState(!hasPendingRollout(), StateConflict.Code.ROLLOUT_IN_PROGRESS) { "A rollout is in progress" }
        checkNotPublishing()
        val draft = draft ?: createDraft()
        files.forEach(draft::upload)
    }

    /** Replaces a draft file with a new upload, which becomes the newest file. */
    fun replaceFile(name: String, file: PolicyFile) {
        checkState(!hasPendingRollout(), StateConflict.Code.ROLLOUT_IN_PROGRESS) { "A rollout is in progress" }
        checkNotPublishing()
        val draft = requireDraft()
        draft.remove(name)
        draft.upload(file)
    }

    fun removeFile(name: String) {
        checkNotPublishing()
        requireDraft().remove(name)
    }

    fun startProcessing(name: String, progress: Int) = requireDraft().updateFile(name) { it.processing(progress) }

    fun markProcessed(name: String, rules: List<Rule>) = requireDraft().updateFile(name) { it.processed(rules) }

    /** Stores a file's rules while they are indexed; [markIndexed] then marks the file processed. */
    fun storeRulesToIndex(name: String, rules: List<Rule>) = requireDraft().updateFile(name) { it.indexing(rules) }

    fun markIndexed(name: String) = requireDraft().updateFile(name) { it.processed(it.rules) }

    fun markFailed(name: String, reason: FailureReason) = requireDraft().updateFile(name) { it.failed(reason) }

    fun markBlocked(name: String, reason: BlockReason) = requireDraft().updateFile(name) { it.blocked(reason) }

    fun recordUnsafeLinks(name: String, links: List<String>) = requireDraft().updateFile(name) { it.withUnsafeLinks(links) }

    /**
     * The draft's coverage gap, checked once no file is queued or processing; the previous version is the current one
     * (the latest rollout), also for a restored draft.
     */
    fun coverageGap(): CoverageGap? {
        val draft = draft?.takeIf { it.isSettled } ?: return null
        return CoverageGap.find(draft.rules.active, currentVersion?.rules?.active.orEmpty())
    }

    fun discardDraft() {
        checkNotPublishing()
        versions.remove(requireDraft())
    }

    /** Changes of a version (the draft by default) against the version live in [country]. */
    fun changesAgainstLive(country: String, version: PolicyVersion = requireDraft()): PolicyChanges {
        val versionRules = version.rules.active.filter { it.scope.appliesIn(country) }
        val liveRules = liveVersion(country)?.rules?.active.orEmpty().filter { it.scope.appliesIn(country) }
        return PolicyChanges.between(liveRules, versionRules)
    }

    /** Requests and completes a publish in one step, for callers with nothing to index (see [requestPublish]). */
    fun publish(scheduled: Map<String, Instant> = emptyMap(), publishedBy: String? = null, gapFix: GapFix? = null) {
        requestPublish(scheduled, publishedBy, gapFix)
        completePublish()
    }

    /**
     * Checks that the draft can be published and records the request; [completePublish] activates it once its rules
     * are indexed. It activates now in every country it covers, unless a later date is given for that country.
     * A coverage gap needs [gapFix], which is applied in the same step, so its rule is indexed with the others.
     * The draft and the rollout cannot change until the publish completes or is cancelled.
     */
    fun requestPublish(scheduled: Map<String, Instant>, publishedBy: String?, gapFix: GapFix? = null): PolicyVersion {
        val draft = requireDraft()
        checkNotPublishing()
        checkState(!draft.hasBlockedFiles, StateConflict.Code.BLOCKED_FILES) { "Remove or replace blocked files to publish" }
        checkState(draft.isReadyToPublish, StateConflict.Code.FILES_NOT_PROCESSED) { "Every file must be processed before publishing" }
        checkState(!hasPendingRollout(), StateConflict.Code.ROLLOUT_IN_PROGRESS) { "A rollout is in progress" }
        requireValidRollout(draft, scheduled)
        val gap = coverageGap()
        if (gap != null) {
            val fix = gapFix ?: throw StateConflict(StateConflict.Code.GAP_FIX_REQUIRED, "Choose how managers reach HR for sensitive cases before publishing")
            draft.addVersionRules(gap.rulesFor(fix, ::fileIdOf))
        }
        draft.requestPublish(PublishRequest(clock.instant(), publishedBy, scheduled))
        return draft
    }

    fun reportPublishProgress(percent: Int) {
        val draft = requirePublishing()
        draft.requestPublish(draft.publishRequest!!.copy(progress = percent))
    }

    /** Activates the requested publish; a date that passed while the rules were indexed activates now. */
    fun completePublish() {
        val draft = requirePublishing()
        val request = draft.publishRequest!!
        val now = clock.instant()
        rollOut(draft, request.scheduled.mapValues { (_, at) -> maxOf(at, now) })
        draft.markPublished(now, request.requestedBy)
    }

    /** Drops the request (e.g. the publish could not start); a gap fix it applied stays in the draft. */
    fun cancelPublish() {
        requirePublishing().requestPublish(null)
    }

    /** The id of the file a previous version's rule was extracted from. */
    private fun fileIdOf(rule: Rule): UUID? =
        currentVersion?.files?.firstOrNull { it.name == rule.sourceFile }?.id

    /**
     * Starts a draft from a version that left production, replacing the draft the Admin saw ([replacing], null when
     * there was none). It copies the version's files and own rules, ids included, so their stored embeddings and
     * translations are reused; it goes live only when published like any draft.
     */
    fun restore(versionNumber: Int, replacing: UUID? = null): PolicyVersion {
        checkNotPublishing()
        checkState(!hasPendingRollout(), StateConflict.Code.ROLLOUT_IN_PROGRESS) { "A rollout is in progress" }
        val version = requireNotNull(publishedVersions.firstOrNull { it.number == versionNumber && stateOf(it) == VersionState.PREVIOUS }) {
            "Version $versionNumber is not a previous version"
        }
        checkState(draft?.id == replacing, StateConflict.Code.DRAFT_CHANGED) { "The draft changed; refresh and try again" }
        draft?.let(versions::remove)
        return createDraft(from = version)
    }

    /** Per-country state of a version: live, scheduled, superseded by another version, or never published. */
    fun rolloutOf(version: PolicyVersion): List<CountryRollout> {
        val now = clock.instant()
        val own = rollout.filter { it.version == version.number }
        val countries = (version.countries + own.map { it.country }).sorted()
        return countries.map { country ->
            val live = liveActivation(country)
            val pending = own.firstOrNull { it.country == country && it.activatesAt.isAfter(now) }
            when {
                live?.version == version.number -> CountryRollout(country, CountryState.LIVE, live.activatesAt)
                pending != null -> CountryRollout(country, CountryState.SCHEDULED, pending.activatesAt)
                own.any { it.country == country } -> CountryRollout(country, CountryState.SUPERSEDED)
                else -> CountryRollout(country, CountryState.NOT_PUBLISHED)
            }
        }
    }

    fun stateOf(version: PolicyVersion): VersionState {
        if (version.status == VersionStatus.DRAFT) return VersionState.DRAFT
        val states = rolloutOf(version).map { it.state }
        return when {
            CountryState.SCHEDULED in states -> VersionState.ROLLING_OUT
            CountryState.LIVE in states -> VersionState.LIVE
            else -> VersionState.PREVIOUS
        }
    }

    private fun liveActivation(country: String): Activation? {
        val now = clock.instant()
        return rollout
            .filter { it.country == country && !it.activatesAt.isAfter(now) }
            .sortedBy { it.activatesAt }
            .lastOrNull()
    }

    private fun requireValidRollout(version: PolicyVersion, scheduled: Map<String, Instant>) {
        val countries = version.countries
        require(countries.isNotEmpty()) { "Version has no rules" }
        require(countries.containsAll(scheduled.keys)) { "Activation dates must target countries covered by the version" }
        require(scheduled.values.none { it.isBefore(clock.instant()) }) { "Activation dates cannot be in the past" }
    }

    private fun rollOut(version: PolicyVersion, scheduled: Map<String, Instant>) {
        requireValidRollout(version, scheduled)
        val countries = version.countries
        val now = clock.instant()
        countries.forEach { rollout.add(Activation(it, version.number, scheduled[it] ?: now)) }
        currentVersion = version
    }

    /** A new draft starts from a version's files and its kept or Admin-set rules: the current version by default. */
    private fun createDraft(from: PolicyVersion? = currentVersion): PolicyVersion {
        val number = (versions.maxOfOrNull { it.number } ?: 0) + 1
        return PolicyVersion(
            UUID.randomUUID(), number, clock.instant(), from?.files.orEmpty(),
            versionRules = from?.versionRules.orEmpty(),
        ).also(versions::add)
    }

    private fun requireDraft(): PolicyVersion = draft ?: throw StateConflict(StateConflict.Code.NO_DRAFT, "No draft")

    private fun requirePublishing(): PolicyVersion = checkNotNull(draft?.takeIf { it.isPublishing }) { "No publish in progress" }

    private fun checkNotPublishing() =
        checkState(draft?.isPublishing != true, StateConflict.Code.PUBLISH_IN_PROGRESS) { "The draft is being published" }

    companion object {
        /** Rebuilds a stored policy. */
        internal fun rehydrate(
            companyId: String,
            clock: Clock,
            versions: List<PolicyVersion>,
            activations: List<Activation>,
            currentVersionNumber: Int?,
        ) = Policy(companyId, clock).apply {
            this.versions.addAll(versions)
            rollout.addAll(activations)
            currentVersion = versions.firstOrNull { it.number == currentVersionNumber }
        }
    }
}
