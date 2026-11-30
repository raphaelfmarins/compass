package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.RuleOrigin
import ai.voxa.compass.domain.policy.TextLanguage
import ai.voxa.compass.domain.policy.TextScreening
import ai.voxa.compass.domain.situation.CheckStatus
import ai.voxa.compass.domain.situation.CheckedPolicy
import ai.voxa.compass.domain.situation.Clarify
import ai.voxa.compass.domain.situation.ClarifyField
import ai.voxa.compass.domain.situation.ClarifyOption
import ai.voxa.compass.domain.situation.HrContact
import ai.voxa.compass.domain.situation.LinkSafety
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.RuleApplied
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.domain.situation.SourceRef
import ai.voxa.compass.domain.situation.Trace
import java.time.Instant
import java.util.UUID

/** A rule the answer may cite, with the file it comes from. The model refers to it by [ref] (R1, R2, ...). */
data class Candidate(val ref: String, val rule: Rule, val fileId: UUID?) {
    /** The policy, named after its file without the extension; rules set by an Admin have none. */
    val policy: String get() = rule.sourceFile?.substringBeforeLast('.') ?: ADMIN_POLICY

    val source: SourceRef
        get() = SourceRef(
            label = listOfNotNull(policy, rule.section?.let(::sectionLabel)).joinToString(" · "),
            fileId = fileId,
            fileName = rule.sourceFile,
            section = rule.section,
        )

    companion object {
        const val ADMIN_POLICY = "HR contact"

        /** Candidates in rank order, numbered R1, R2, ...; [version] tells each rule's file id. */
        fun of(rules: List<Rule>, version: PolicyVersion): List<Candidate> = rules.mapIndexed { index, rule ->
            val fileId = when (rule.origin) {
                RuleOrigin.FILE -> version.files.firstOrNull { it.name == rule.sourceFile }?.id
                RuleOrigin.PREVIOUS_VERSION -> rule.sourceFileId
                RuleOrigin.ADMIN -> null
            }
            Candidate("R${index + 1}", rule, fileId)
        }

        private fun sectionLabel(section: String) = if (section.first().isDigit()) "§$section" else section
    }
}

/** What the answer model returns; rule references are [Candidate.ref]s. */
data class AnswerDraft(
    val clarifyContract: Boolean = false,
    val clarifyQuestion: String? = null,
    val route: Route? = null,
    val notCovered: Boolean = false,
    val verdict: String? = null,
    val why: String? = null,
    val citedRefs: List<String> = emptyList(),
    val appliedRef: String? = null,
    val overriddenRefs: List<String> = emptyList(),
    val overriddenBecause: String? = null,
    val nextSteps: List<String> = emptyList(),
    val wellbeing: String? = null,
    val hrMessage: String? = null,
    val assumptions: List<String> = emptyList(),
)

/** Where the answer's rules come from: the version and when it took effect in the situation's country. */
data class VersionInForce(val number: Int, val effectiveAt: Instant?)

class AnswerUnavailableException(message: String) : RuntimeException(message)

/**
 * Turns the model's draft into the reply the manager sees, enforcing the pipeline's rules: sensitive situations and
 * questions no policy covers go to HR; a contract question is asked only when the model says the answer depends on the
 * contract, the rules on the cited topics really differ by contract, the contract is unknown and the situation is neither sensitive nor uncovered; only candidate rules are cited; HR routes always get an HR contact: the policy's usable
 * contact rule, else a generic line in the answer [Language], left out when the reply has an HR message (the draft
 * already says to contact HR); unsafe links are removed everywhere; internal refs (R1,
 * POL-12) are removed from every text the manager reads. Texts in another language are translated later
 * (ReplyLanguage).
 *
 * An uncovered answer is a plain message (docs/assistant-voice.md, "When there is nothing to answer from"): the
 * verdict holds the whole message, with its sources and the HR contact, and no why, next steps, wellbeing or HR draft.
 * An HR answer the model writes in that shape is marked uncovered, so the flag and the shape always agree.
 */
object ReplyAssembly {
    fun assemble(
        draft: AnswerDraft,
        candidates: List<Candidate>,
        context: SituationContext,
        sensitive: Boolean,
        links: LinkSafety,
        version: VersionInForce?,
        language: Language,
    ): Reply {
        val byRef = candidates.associateBy { it.ref }
        val cited = draft.citedRefs.mapNotNull(byRef::get).distinct()
        val notCovered = draft.notCovered || draft.isPlainHrMessage(sensitive)
        if (!sensitive && !notCovered) contractQuestion(draft, candidates, cited, context, language)?.let { return Reply.clarifying(it) }
        val clean = { text: String -> InternalRefs.strip(links.clean(text), language) }
        val verdict = draft.verdict?.let(clean)?.takeIf { it.isNotBlank() } ?: throw AnswerUnavailableException("The model returned no verdict")
        val applied = draft.appliedRef?.let(byRef::get) ?: cited.firstOrNull()
        val overridden = draft.overriddenRefs.mapNotNull(byRef::get).toSet() - cited.toSet()
        val route = when {
            sensitive || notCovered -> Route.HR_ESCALATION
            else -> draft.route ?: Route.HR_ALIGNMENT
        }
        val toHr = route != Route.SELF_SERVICE
        val sections = !notCovered
        val hrMessage = draft.hrMessage?.takeIf { toHr && sections }?.let(clean)?.takeIf { it.isNotBlank() }
        val hrContact = if (toHr) hrContact(candidates, cited, links, language).takeUnless { it.source == null && hrMessage != null } else null
        return Reply(
            kind = ReplyKind.ANSWER,
            route = route,
            notCovered = notCovered,
            verdict = verdict,
            why = draft.why?.takeIf { sections }?.let(clean)?.takeIf { it.isNotBlank() },
            sources = cited.map { it.source },
            nextSteps = if (sections) draft.nextSteps.map(clean).filter { it.isNotBlank() } else emptyList(),
            wellbeing = draft.wellbeing?.takeIf { sections }?.let(clean)?.takeIf { it.isNotBlank() },
            hrContact = hrContact,
            hrMessage = hrMessage,
            trace = Trace(
                appliesTo = context,
                policiesChecked = policiesChecked(candidates, cited.toSet() + listOfNotNull(applied), overridden, draft.overriddenBecause?.let(clean)),
                ruleApplied = applied?.let {
                    RuleApplied(links.clean(it.rule.text), it.source, version?.number, version?.effectiveAt, TextLanguage.detect(it.rule.text))
                },
                assumptions = draft.assumptions.map(clean).filter { it.isNotBlank() },
            ),
        )
    }

    /**
     * The reply when there is no rule to answer from (no published policy for the country): the uncovered plain
     * message, written here so no model is called. No HR contact is known, since it would be one of the rules.
     */
    fun nothingToAnswerFrom(language: Language): Reply =
        Reply(ReplyKind.ANSWER, route = Route.HR_ESCALATION, notCovered = true, verdict = NOTHING_TO_ANSWER_FROM.getValue(language))

    /**
     * The contract question, asked when the model says the answer depends on the contract and the rules it relies on
     * (the cited rules and the others on their subjects) really differ by contract: some rule text applies to some
     * contracts and not others (rules a document repeats per contract with the same text do not count). Chips offer
     * those contracts.
     */
    private fun contractQuestion(draft: AnswerDraft, candidates: List<Candidate>, cited: List<Candidate>, context: SituationContext, language: Language): Clarify? {
        if (!draft.clarifyContract || context.contractType != null) return null
        val question = draft.clarifyQuestion?.let { InternalRefs.strip(it, language) }?.takeIf { it.isNotBlank() } ?: return null
        val subjects = cited.map { it.rule.key.subject }.toSet()
        val specific = candidates.filter { (it in cited || it.rule.key.subject in subjects) && !it.rule.scope.contractType.isNullOrBlank() }
        val contracts = specific.map { it.rule.scope.contractType!!.trim() }.distinctBy { it.lowercase() }
        if (contracts.size < 2) return null
        val contractsByText = specific.groupBy({ it.rule.text.trim() }, { it.rule.scope.contractType!!.trim().lowercase() })
        if (contractsByText.values.all { it.toSet().size == contracts.size }) return null
        return Clarify(ClarifyField.CONTRACT, question, contracts.map { ClarifyOption(it, it) })
    }

    /** An HR answer with only a message (no why, next steps or HR draft) is the plain not-covered shape, whatever the flag says. */
    private fun AnswerDraft.isPlainHrMessage(sensitive: Boolean): Boolean =
        (sensitive || route != Route.SELF_SERVICE) && why.isNullOrBlank() && nextSteps.all { it.isBlank() } && hrMessage.isNullOrBlank()

    /**
     * The HR contact for the situation, from the usable contact rules: one the answer cites (e.g. the Ethics Line for a
     * report about the manager's own manager); else the first of a cited policy; else the general one: set by an Admin
     * or kept from the previous version, or the first by policy and section. Retrieval rank is ignored, so a clause for
     * a specific case is never picked by similarity.
     *
     * Extraction also files clauses that only say a case is HR-led as contacts (the authority matrix's harassment
     * escalation clause), so a contact rule from a file that the answer does not cite is usable only when it names an
     * email, link or channel. With no usable contact, a generic line in the answer [language] alone.
     */
    private fun hrContact(candidates: List<Candidate>, cited: List<Candidate>, links: LinkSafety, language: Language): HrContact {
        val contacts = candidates.filter { it.rule.isHrContact }.associateWith { contactOf(it, links, language) }
            .filter { (candidate, contact) -> candidate in cited || candidate.rule.origin != RuleOrigin.FILE || contact.isReachable }
        val ordered = contacts.keys
            .sortedWith(compareBy<Candidate> { it.rule.origin == RuleOrigin.FILE }.thenBy { it.policy }.thenBy(SECTION_ORDER) { it.rule.section.orEmpty() })
        val citedPolicies = cited.map { it.policy }.toSet()
        val contact = cited.firstOrNull { it in contacts } ?: ordered.firstOrNull { it.policy in citedPolicies } ?: ordered.firstOrNull()
        return contact?.let(contacts::getValue) ?: HrContact(REACH_HR.getValue(language))
    }

    /** The contact rule's instruction, without unsafe links or internal ids, and the email, link and channels it names. */
    private fun contactOf(contact: Candidate, links: LinkSafety, language: Language): HrContact {
        val text = links.clean(contact.rule.text)
        return HrContact(
            text = InternalRefs.strip(text, language),
            emails = EMAIL.findAll(text).map { it.value }.distinct().toList(),
            links = TextScreening.links(text).filter(links::isSafe),
            channels = CHANNEL.findAll(text).map { it.value }.distinct().toList(),
            source = contact.source,
        )
    }

    private val HrContact.isReachable: Boolean get() = emails.isNotEmpty() || links.isNotEmpty() || channels.isNotEmpty()

    private fun policiesChecked(
        candidates: List<Candidate>,
        used: Set<Candidate>,
        overridden: Set<Candidate>,
        because: String?,
    ): List<CheckedPolicy> = candidates.groupBy { it.policy }.map { (policy, rules) ->
        val applied = rules.firstOrNull { it in used }
        val replaced = rules.firstOrNull { it in overridden }
        when {
            applied != null -> CheckedPolicy(policy, CheckStatus.APPLIED, source = applied.source)
            replaced != null -> CheckedPolicy(policy, CheckStatus.OVERRIDDEN, because?.takeIf { it.isNotBlank() }, replaced.source)
            else -> CheckedPolicy(policy, CheckStatus.NOT_APPLICABLE, source = rules.first().source)
        }
    }.sortedBy { it.status.ordinal }

    private val NOTHING_TO_ANSWER_FROM = mapOf(
        Language.EN_US to "Your company's policies in Compass don't cover this yet, so I'd rather not guess. " +
            "HR is the best place to check. Happy to help with anything else in the meantime.",
        Language.PT_BR to "As políticas da sua empresa no Compass ainda não cobrem isso, então prefiro não arriscar. " +
            "O RH é o melhor lugar para confirmar. Posso ajudar com qualquer outra coisa enquanto isso.",
        Language.FR_FR to "Les politiques de votre entreprise dans Compass ne couvrent pas encore ce sujet, je préfère donc ne pas deviner. " +
            "Les RH sont les mieux placés pour vous répondre. Je reste disponible pour toute autre question.",
    )

    private val REACH_HR = mapOf(
        Language.EN_US to "Contact HR",
        Language.PT_BR to "Fale com o RH",
        Language.FR_FR to "Contactez les RH",
    )

    /** Section numbers compared part by part (5.6 before 10.1); a section without a number sorts last. */
    private val SECTION_ORDER = Comparator<String> { a, b ->
        val numbers = { s: String -> Regex("\\d+").findAll(s).map { it.value.toInt() }.toList().ifEmpty { listOf(Int.MAX_VALUE) } }
        val (x, y) = numbers(a) to numbers(b)
        x.zip(y).map { (i, j) -> i.compareTo(j) }.firstOrNull { it != 0 } ?: x.size.compareTo(y.size)
    }

    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")

    /** A chat channel such as #people-br (not part of a link or a word). */
    private val CHANNEL = Regex("(?<![\\w/#&])#[\\p{L}0-9][\\p{L}0-9_-]*")
}
