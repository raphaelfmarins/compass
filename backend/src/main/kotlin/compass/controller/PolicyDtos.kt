package compass.controller

import compass.domain.policy.BlockReason
import compass.domain.policy.CountryState
import compass.domain.policy.FailureReason
import compass.domain.policy.FileStatus
import compass.domain.policy.GapFix
import compass.domain.policy.Policy
import compass.domain.policy.PolicyFile
import compass.domain.policy.PolicyVersion
import compass.domain.policy.RejectionReason
import compass.domain.policy.Rule
import compass.domain.policy.RuleOrigin
import compass.domain.policy.RuleTopic
import compass.domain.policy.SharedChange
import compass.domain.policy.SharedRule
import compass.domain.policy.VersionState
import compass.service.RuleTranslation
import compass.service.UploadResult
import compass.service.VersionChanges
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
    /** Draft only, while it is being published: how far, in percent. */
    val publishProgress: Int? = null,
)

/** A publish that was accepted and runs in the background. */
data class PublishStateDto(val versionId: UUID, val progress: Int)

fun PolicyVersion.toPublishStateDto() = PublishStateDto(id, publishRequest?.progress ?: 0)

data class ChangeCountsDto(val country: String, val added: Int, val changed: Int, val removed: Int)

data class CountryRolloutDto(val country: String, val state: CountryState, val activatesAt: Instant?)

data class CoverageGapDto(val missingCountries: List<String>, val previousContact: String?)

data class TopicDto(val code: RuleTopic, val ruleCount: Int)

data class RuleDto(
    val id: UUID,
    val topic: RuleTopic,
    val text: String,
    val origin: RuleOrigin,
    val appliesTo: AppliesTo,
    val source: Source?,
    val replaces: Replaces?,
    /** The text in the Admin's language when the rule is written in another one; only when a language is asked. */
    val translation: Translation? = null,
) {
    /** Every country the rule applies to: a rule of a global policy lists them all. */
    data class AppliesTo(val countries: List<String>, val contractType: String?)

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

    data class Item(val type: ChangeType, val topic: RuleTopic, val before: RuleDto?, val after: RuleDto?)
}

data class PublishRequest(val activations: List<Activation>, val gapFix: GapFixDto? = null) {
    data class Activation(val country: Country, val activatesAt: Instant? = null)

    fun toMap(): Map<String, Instant?> {
        require(activations.isNotEmpty()) { "At least one activation is required" }
        return activations.associate { it.country.name to it.activatesAt }
    }
}

data class GapFixDto(val type: Type, val contact: String? = null) {
    enum class Type { KEEP_PREVIOUS, SET_HERE }

    fun toDomain(): GapFix = when (type) {
        Type.KEEP_PREVIOUS -> GapFix.KeepPrevious
        Type.SET_HERE -> GapFix.SetHere(contact.orEmpty().trim())
    }
}

fun Policy.toOverviewDto() = PolicyOverviewDto(
    versions = allVersions.reversed().map(::toVersionDto),
    rolloutPending = hasPendingRollout(),
)

fun Policy.toVersionDto(version: PolicyVersion): PolicyVersionDto {
    val state = stateOf(version)
    return PolicyVersionDto(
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
        publishProgress = version.publishRequest?.progress,
    )
}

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
    ruleCount = SharedRule.of(rules).size.takeIf { status == FileStatus.PROCESSED },
    countries = rules.flatMap { it.scope.countries }.distinct().sorted().takeIf { status == FileStatus.PROCESSED },
    failureReason = failureReason,
    blockReason = blockReason?.kind,
    blockPage = blockReason?.page,
    hiddenLinkCount = unsafeLinks.size.takeIf { it > 0 },
)

/** The version's rules, each once with every country it applies to, that apply in [country] (any when absent). */
fun PolicyVersion.sharedRulesIn(country: String?): List<SharedRule> = SharedRule.of(rules.active).filter { it.appliesIn(country) }

/** The older rule that a copy of [rule] replaces, if any. */
fun PolicyVersion.replacedBy(rule: SharedRule): Rule? = rule.copies.firstNotNullOfOrNull(rules::replacedBy)

/** Maps a rule of this version that applies in [countries], with the rule it [replaced] when given. */
fun PolicyVersion.toDto(
    rule: Rule,
    countries: List<String>,
    replaced: Rule? = null,
    translations: Map<UUID, RuleTranslation> = emptyMap(),
): RuleDto = RuleDto(
    id = rule.id,
    topic = rule.topic,
    text = rule.text,
    origin = rule.origin,
    appliesTo = RuleDto.AppliesTo(countries, rule.scope.contractType),
    source = sourceOf(rule),
    replaces = replaced?.let { RuleDto.Replaces(it.text, it.sourceFile, translations[it.id]?.toDto()) },
    translation = translations[rule.id]?.toDto(),
)

private fun RuleTranslation.toDto() = RuleDto.Translation(from, text)

/** A file rule's source is one of the version's files; a kept rule names its original file; Admin rules have none. */
private fun PolicyVersion.sourceOf(rule: Rule): RuleDto.Source? = when (rule.origin) {
    RuleOrigin.FILE -> files.first { it.name == rule.sourceFile }.let { RuleDto.Source(it.id, it.name, rule.section) }
    RuleOrigin.PREVIOUS_VERSION -> rule.sourceFileId?.let { id -> rule.sourceFile?.let { RuleDto.Source(id, it, rule.section) } }
    RuleOrigin.ADMIN -> null
}

/**
 * Changes in [country] (every country when absent), each once with the countries it is made in; the rules of the
 * changes listed come with the translations [translationsOf] finds for them.
 */
fun VersionChanges.toDto(
    country: String?,
    type: ChangeType?,
    translationsOf: (List<Rule>) -> Map<UUID, RuleTranslation> = { emptyMap() },
): ChangeListDto {
    val changes = SharedChange.of(byCountry).filter { country == null || country in it.countries }
    val listed = changes.filter { type == null || it.kind.name == type.name }
    val translations = translationsOf(listed.flatMap { listOfNotNull(it.before, it.after) })
    val items = listed.map { change ->
        ChangeListDto.Item(
            type = ChangeType.valueOf(change.kind.name),
            topic = change.topic,
            before = change.before?.let { live.getValue(change.countries.first())!!.toDto(it, change.countries, translations = translations) },
            after = change.after?.let { version.toDto(it, change.countries, translations = translations) },
        )
    }
    fun count(kind: SharedChange.Kind) = changes.count { it.kind == kind }
    return ChangeListDto(
        counts = ChangeListDto.Counts(count(SharedChange.Kind.ADDED), count(SharedChange.Kind.CHANGED), count(SharedChange.Kind.REMOVED)),
        items = items,
    )
}
