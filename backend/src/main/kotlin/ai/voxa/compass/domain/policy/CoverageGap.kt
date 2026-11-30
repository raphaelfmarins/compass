package ai.voxa.compass.domain.policy

import ai.voxa.compass.domain.StateConflict
import ai.voxa.compass.domain.checkState
import java.util.UUID

/**
 * The only coverage gap: the draft must say how managers reach HR for sensitive cases, in every country it covers.
 * [previousRules] are the previous version's HR contact rules, limited to the missing countries.
 */
data class CoverageGap(val missingCountries: Set<String>, val previousRules: List<Rule>) {
    /** True when "Keep previous version" can close the gap in every missing country. */
    val canKeepPrevious: Boolean get() = previousRules.flatMap { it.scope.countries }.toSet().containsAll(missingCountries)

    val previousContact: String? get() = previousRules.takeIf { canKeepPrevious }?.map { it.text }?.distinct()?.joinToString(" ")

    /** Rules that close the gap with [fix]; [sourceFileId] finds the id of a kept rule's file. */
    fun rulesFor(fix: GapFix, sourceFileId: (Rule) -> UUID?): List<Rule> = when (fix) {
        GapFix.KeepPrevious -> {
            checkState(canKeepPrevious, StateConflict.Code.NO_PREVIOUS_CONTACT) { "The previous version has no HR contact for sensitive cases to keep" }
            previousRules.map {
                it.copy(id = UUID.randomUUID(), origin = RuleOrigin.PREVIOUS_VERSION, sourceFileId = it.sourceFileId ?: sourceFileId(it))
            }
        }
        is GapFix.SetHere -> listOf(
            Rule(HR_CONTACT_SUBJECT, Scope(missingCountries.sorted()), fix.contact, sourceFile = null, origin = RuleOrigin.ADMIN, topic = HR_CONTACT_TOPIC),
        )
    }

    companion object {
        /** The fixed subject the rule-extraction prompt (v2 as a topic, v5 as a subject) gives to this rule. */
        const val HR_CONTACT_SUBJECT = "hr contact for sensitive cases"

        /** The topic of an HR contact set by an Admin, as the rule-extraction prompt (v5) files it. */
        val HR_CONTACT_TOPIC = RuleTopic.CONDUCT

        /** The gap of [draft] rules, or null when every country they cover has an HR contact (or there are no rules). */
        fun find(draft: List<Rule>, previous: List<Rule>): CoverageGap? {
            val countries = draft.flatMap { it.scope.countries }.toSet()
            val covered = draft.filter { it.isHrContact }.flatMap { it.scope.countries }.toSet()
            val missing = countries - covered
            if (missing.isEmpty()) return null
            val kept = previous.filter { it.isHrContact && it.scope.contractType == null && it.scope.countries.any(missing::contains) }
                .map { it.inCountries(it.scope.countries.filter(missing::contains)) }
            return CoverageGap(missing, kept)
        }
    }
}

/** How an Admin closes the coverage gap when publishing. */
sealed interface GapFix {
    data object KeepPrevious : GapFix

    data class SetHere(val contact: String) : GapFix {
        init {
            require(contact.isNotBlank()) { "Add a link, email or channel" }
            require(contact.length <= MAX_CONTACT_LENGTH) { "The contact must have at most $MAX_CONTACT_LENGTH characters" }
        }
    }

    companion object {
        const val MAX_CONTACT_LENGTH = 500
    }
}
