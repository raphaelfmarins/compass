package ai.voxa.compass.domain.situation

import java.time.Instant
import java.util.UUID

/** The pipeline route; it gives the situation its colour and label. */
enum class Route { SELF_SERVICE, HR_ALIGNMENT, HR_ESCALATION }

enum class ReplyKind { ANSWER, CLARIFY, SMALL_TALK }

/**
 * A manager message that is not a situation, answered with a short fixed line the web writes in the manager's language:
 * thanks, an acknowledgement or a goodbye; or a greeting or a question about what Compass does. Any other question,
 * unrelated ones included, goes through the answer pipeline.
 */
enum class SmallTalk { ACKNOWLEDGEMENT, INTRODUCTION }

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

/**
 * How to reach HR: the policy's contact rule ([text] its instruction, translated when needed, with the email, link and
 * channels it names), or only a generic line in the answer language when the policy has no usable contact.
 */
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

/**
 * A manager-facing text of a reply. [Original.index] tells which next step, which trace assumption, or which entry of
 * the trace's policies checked (its note: why the policy was overridden).
 */
enum class ReplyField { VERDICT, WHY, NEXT_STEP, WELLBEING, HR_CONTACT, HR_MESSAGE, CLARIFY_QUESTION, ASSUMPTION, OVERRIDDEN_BECAUSE }

/**
 * A reply text the pipeline translated into the answer language because the model wrote it in another one: the text
 * as written and its language ([from]: en, pt or fr), so the manager can see the original.
 */
data class Original(val field: ReplyField, val from: String, val text: String, val index: Int? = null)

/**
 * An assistant reply: an answer (verdict, why with sources, next steps), one clarifying question with chips, or small
 * talk (only its [smallTalk] code; no text, sources or route).
 */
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
    /** The originals of the texts translated into the answer language. */
    val originals: List<Original> = emptyList(),
    val smallTalk: SmallTalk? = null,
) {
    init {
        require(kind != ReplyKind.ANSWER || (route != null && verdict != null)) { "An answer needs a route and a verdict" }
        require(kind != ReplyKind.CLARIFY || clarify != null) { "A clarifying reply needs its question" }
        require(kind != ReplyKind.SMALL_TALK || smallTalk != null) { "A small-talk reply needs its code" }
    }

    companion object {
        fun clarifying(clarify: Clarify) = Reply(ReplyKind.CLARIFY, clarify = clarify)

        fun smallTalk(smallTalk: SmallTalk) = Reply(ReplyKind.SMALL_TALK, smallTalk = smallTalk)
    }
}
