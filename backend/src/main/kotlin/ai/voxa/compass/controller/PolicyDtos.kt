package ai.voxa.compass.controller

import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.domain.policy.CountryState
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.domain.policy.FileStatus
import ai.voxa.compass.domain.policy.GapFix
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.domain.policy.RejectionReason
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.RuleOrigin
import ai.voxa.compass.domain.policy.VersionState
import ai.voxa.compass.service.RuleTranslation
import ai.voxa.compass.service.UploadResult
import ai.voxa.compass.service.VersionChanges
import java.time.Instant
import java.util.UUID

enum class Country { BR, FR, US }

enum class ChangeType { ADDED, CHANGED, REMOVED, KEPT }

data class PolicyOverviewDto(val versions: List<PolicyVersionDto>, val rolloutPending: Boolean)

data class PolicyVersionDto(
    val id: UUID,
    val number: Int,
    val status: VersionState,
    val createdAt: Instant,
    val publishedAt: Instant?,
    val publishedBy: String?,
    val changeCounts: List<ChangeCountsDto>?,
    val progress: Int?,
    val coverageGap: CoverageGapDto?,
    val countries: List<CountryRolloutDto>,
)

data class ChangeCountsDto(val country: String, val added: Int, val changed: Int, val removed: Int)

data class CountryRolloutDto(val country: String, val state: CountryState, val activatesAt: Instant?)

data class CoverageGapDto(val missingCountries: List<String>, val previousContact: String?)

data class TopicDto(val name: String, val ruleCount: Int)

data class RuleDto(
    val id: UUID,
    val topic: String,
    val text: String,
    val origin: RuleOrigin,
    val appliesTo: AppliesTo,
    val source: Source?,
    val replaces: Replaces?,
    /** The text in the Admin's language when the rule is written in another one; only when a language is asked. */
    val translation: Translation? = null,
) {
    data class AppliesTo(val country: String, val contractType: String?)

    data class Source(val fileId: UUID, val fileName: String, val section: String?)

    data class Replaces(val text: String, val fileName: String?, val translation: Translation? = null)

    data class Translation(val from: String, val text: String)
}

data class PolicyFileDto(
    val id: UUID,
    val name: String,
    val status: FileStatus,
    val progress: Int,
    val uploadedAt: Instant,
    val sizeBytes: Long,
    val ruleCount: Int?,
    val countries: List<String>?,
    val failureReason: FailureReason?,
    val blockReason: BlockReason.Kind?,
    val blockPage: Int?,
    val hiddenLinkCount: Int?,
)

data class UploadResultDto(val accepted: List<PolicyFileDto>, val rejected: List<Rejected>) {
    data class Rejected(val name: String, val reason: RejectionReason)
}

data class ChangeListDto(val counts: Counts, val items: List<Item>) {
    data class Counts(val added: Int, val changed: Int, val removed: Int)

    data class Item(val type: ChangeType, val topic: String, val before: RuleDto?, val after: RuleDto?)
}

data class RolloutRequest(val activations: List<Activation>) {
    data class Activation(val country: Country, val activatesAt: Instant? = null)

    fun toMap(): Map<String, Instant?> = activationsByCountry(activations)
}

data class PublishRequest(val activations: List<RolloutRequest.Activation>, val gapFix: GapFixDto? = null) {
    fun toMap(): Map<String, Instant?> = activationsByCountry(activations)
}

data class GapFixDto(val type: Type, val contact: String? = null) {
    enum class Type { KEEP_PREVIOUS, SET_HERE }

    fun toDomain(): GapFix = when (type) {
        Type.KEEP_PREVIOUS -> GapFix.KeepPrevious
        Type.SET_HERE -> GapFix.SetHere(contact.orEmpty().trim())
    }
}

private fun activationsByCountry(activations: List<RolloutRequest.Activation>): Map<String, Instant?> {
    require(activations.isNotEmpty()) { "At least one activation is required" }
    return activations.associate { it.country.name to it.activatesAt }
}

fun Policy.toOverviewDto() = PolicyOverviewDto(
    versions = allVersions.reversed().map { version ->
        val state = stateOf(version)
        PolicyVersionDto(
            id = version.id,
            number = version.number,
            status = state,
            createdAt = version.createdAt,
            publishedAt = version.publishedAt,
            publishedBy = version.publishedBy,
            changeCounts = version.countries.sorted().map { country ->
                val changes = changesAgainstLive(country, version)
                ChangeCountsDto(country, changes.added.size, changes.changed.size, changes.removed.size)
            }.takeIf { state == VersionState.DRAFT || state == VersionState.ROLLING_OUT },
            progress = version.progress.takeIf { state == VersionState.DRAFT },
            coverageGap = coverageGap()?.takeIf { state == VersionState.DRAFT }
                ?.let { CoverageGapDto(it.missingCountries.sorted(), it.previousContact) },
            countries = rolloutOf(version).map { CountryRolloutDto(it.country, it.state, it.activatesAt) },
        )
    },
    rolloutPending = hasPendingRollout(),
)

fun UploadResult.toDto() = UploadResultDto(
    accepted = accepted.map { it.toDto() },
    rejected = rejected.map { UploadResultDto.Rejected(it.name, it.reason) },
)

fun PolicyFile.toDto() = PolicyFileDto(
    id = id,
    name = name,
    status = status,
    progress = progress,
    uploadedAt = uploadedAt,
    sizeBytes = sizeBytes,
    ruleCount = rules.size.takeIf { status == FileStatus.PROCESSED },
    countries = rules.map { it.scope.country }.distinct().sorted().takeIf { status == FileStatus.PROCESSED },
    failureReason = failureReason,
    blockReason = blockReason?.kind,
    blockPage = blockReason?.page,
    hiddenLinkCount = unsafeLinks.size.takeIf { it > 0 },
)

fun PolicyVersion.rulesIn(country: String): List<Rule> = rules.active.filter { it.scope.country == country }

/** Maps a rule of this version; replaced rules are shown only when requested. */
fun PolicyVersion.toDto(
    rule: Rule,
    withReplaced: Boolean = false,
    translations: Map<UUID, RuleTranslation> = emptyMap(),
): RuleDto = RuleDto(
    id = rule.id,
    topic = rule.topic,
    text = rule.text,
    origin = rule.origin,
    appliesTo = RuleDto.AppliesTo(rule.scope.country, rule.scope.contractType),
    source = sourceOf(rule),
    replaces = rules.replacedBy(rule)?.takeIf { withReplaced }
        ?.let { RuleDto.Replaces(it.text, it.sourceFile, translations[it.id]?.toDto()) },
    translation = translations[rule.id]?.toDto(),
)

private fun RuleTranslation.toDto() = RuleDto.Translation(from, text)

/** A file rule's source is one of the version's files; a kept rule names its original file; Admin rules have none. */
private fun PolicyVersion.sourceOf(rule: Rule): RuleDto.Source? = when (rule.origin) {
    RuleOrigin.FILE -> files.first { it.name == rule.sourceFile }.let { RuleDto.Source(it.id, it.name, rule.section) }
    RuleOrigin.PREVIOUS_VERSION -> rule.sourceFileId?.let { id -> rule.sourceFile?.let { RuleDto.Source(id, it, rule.section) } }
    RuleOrigin.ADMIN -> null
}

fun VersionChanges.toDto(type: ChangeType?): ChangeListDto {
    val live = live
    val items = changes.added.map { ChangeListDto.Item(ChangeType.ADDED, it.topic, null, version.toDto(it)) } +
        changes.changed.map {
            ChangeListDto.Item(ChangeType.CHANGED, it.after.topic, live!!.toDto(it.before), version.toDto(it.after))
        } +
        changes.removed.map { ChangeListDto.Item(ChangeType.REMOVED, it.topic, live!!.toDto(it), null) } +
        changes.kept.map { ChangeListDto.Item(ChangeType.KEPT, it.topic, null, version.toDto(it)) }
    return ChangeListDto(
        counts = ChangeListDto.Counts(changes.added.size, changes.changed.size, changes.removed.size),
        items = items.filter { type == null || it.type == type },
    )
}
