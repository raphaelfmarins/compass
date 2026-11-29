package ai.voxa.compass.domain.situation

import java.time.Instant
import java.util.UUID

/** The pipeline route; it gives the situation its colour and label. */
enum class Route { SELF_SERVICE, HR_ALIGNMENT, HR_ESCALATION }

enum class ReplyKind { ANSWER, CLARIFY }

/** Who and where a situation is about, as resolved from the conversation; null fields are not known yet. */
data class SituationContext(
    val person: String? = null,
    val country: String? = null,
    val location: String? = null,
    val contractType: String? = null,
    val agreement: String? = null,
) {
    /** Known values of [newer] win; unknown ones keep what was known. */
    fun updatedWith(newer: SituationContext) = SituationContext(
        person = newer.person ?: person,
        country = newer.country ?: country,
        location = newer.location ?: location?.takeIf { newer.country == null || it.startsWith("${newer.country}-") },
        contractType = newer.contractType ?: contractType,
        agreement = newer.agreement ?: agreement,
    )
}

/** A cited rule; [fileId] is absent for a contact set by an Admin. */
data class SourceRef(val label: String, val fileId: UUID? = null, val fileName: String? = null, val section: String? = null)

data class HrContact(
    val text: String,
    val emails: List<String> = emptyList(),
    val links: List<String> = emptyList(),
    val channels: List<String> = emptyList(),
    val source: SourceRef? = null,
)

enum class ClarifyField { CONTRACT, LOCATION }

data class ClarifyOption(val label: String, val value: String)

data class Clarify(val field: ClarifyField, val question: String, val options: List<ClarifyOption>)

enum class CheckStatus { APPLIED, OVERRIDDEN, NOT_APPLICABLE }

data class CheckedPolicy(val label: String, val status: CheckStatus, val note: String? = null, val source: SourceRef? = null)

/** The rule that decided the answer, quoted in the policy's language ([language]: en, pt or fr, when known). */
data class RuleApplied(
    val quote: String,
    val source: SourceRef,
    val versionNumber: Int? = null,
    val effectiveAt: Instant? = null,
    val language: String? = null,
)

/** "How Compass got here". */
data class Trace(
    val appliesTo: SituationContext,
    val policiesChecked: List<CheckedPolicy>,
    val ruleApplied: RuleApplied?,
    val assumptions: List<String>,
)

/** An assistant reply: an answer (verdict, why with sources, next steps) or one clarifying question with chips. */
data class Reply(
    val kind: ReplyKind,
    val route: Route? = null,
    val notCovered: Boolean = false,
    val verdict: String? = null,
    val why: String? = null,
    val sources: List<SourceRef> = emptyList(),
    val nextSteps: List<String> = emptyList(),
    val wellbeing: String? = null,
    val hrContact: HrContact? = null,
    val hrMessage: String? = null,
    val clarify: Clarify? = null,
    val trace: Trace? = null,
) {
    init {
        require(kind != ReplyKind.ANSWER || (route != null && verdict != null)) { "An answer needs a route and a verdict" }
        require(kind != ReplyKind.CLARIFY || clarify != null) { "A clarifying reply needs its question" }
    }

    companion object {
        fun clarifying(clarify: Clarify) = Reply(ReplyKind.CLARIFY, clarify = clarify)
    }
}
