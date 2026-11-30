package ai.voxa.compass.domain.policy

import ai.voxa.compass.domain.StateConflict
import ai.voxa.compass.domain.checkState
import java.util.UUID

/**
 * The only coverage gap: the draft must say how managers reach HR for sensitive cases, in every country it covers.
 * [previousRules] are the previous version's rules on that topic for the missing countries.
 */
data class CoverageGap(val missingCountries: Set<String>, val previousRules: List<Rule>) {
    /** True when "Keep previous version" can close the gap in every missing country. */
    val canKeepPrevious: Boolean get() = previousRules.map { it.scope.country }.toSet().containsAll(missingCountries)

    val previousContact: String? get() = previousRules.takeIf { canKeepPrevious }?.map { it.text }?.distinct()?.joinToString(" ")

    /** Rules that close the gap with [fix]; [sourceFileId] finds the id of a kept rule's file. */
    fun rulesFor(fix: GapFix, sourceFileId: (Rule) -> UUID?): List<Rule> = when (fix) {
        GapFix.KeepPrevious -> {
            checkState(canKeepPrevious, StateConflict.Code.NO_PREVIOUS_CONTACT) { "The previous version has no HR contact for sensitive cases to keep" }
            previousRules.map {
                it.copy(id = UUID.randomUUID(), origin = RuleOrigin.PREVIOUS_VERSION, sourceFileId = it.sourceFileId ?: sourceFileId(it))
            }
        }
        is GapFix.SetHere -> missingCountries.sorted().map {
            Rule(HR_CONTACT_TOPIC, Scope(it), fix.contact, sourceFile = null, origin = RuleOrigin.ADMIN)
        }
    }

    companion object {
        /** The stable topic the rule-extraction prompt (v2) gives to this rule. */
        const val HR_CONTACT_TOPIC = "hr contact for sensitive cases"

        /** The gap of [draft] rules, or null when every country they cover has an HR contact (or there are no rules). */
        fun find(draft: List<Rule>, previous: List<Rule>): CoverageGap? {
            val countries = draft.map { it.scope.country }.toSet()
            val covered = draft.filter { it.topic == HR_CONTACT_TOPIC }.map { it.scope.country }.toSet()
            val missing = countries - covered
            if (missing.isEmpty()) return null
            val kept = previous.filter { it.topic == HR_CONTACT_TOPIC && it.scope.country in missing && it.scope.contractType == null }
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
