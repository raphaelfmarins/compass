package ai.voxa.compass.domain.policy

data class RuleChange(val before: Rule, val after: Rule)

/** Changes against live; [kept] lists rules kept from the previous version, which are shown but not counted. */
data class PolicyChanges(
    val added: List<Rule>,
    val changed: List<RuleChange>,
    val removed: List<Rule>,
    val kept: List<Rule> = emptyList(),
) {
    companion object {
        fun between(live: List<Rule>, draft: List<Rule>): PolicyChanges {
            val liveByKey = live.associateBy { it.key }
            val draftKeys = draft.map { it.key }.toSet()
            val (kept, compared) = draft.partition { it.origin == RuleOrigin.PREVIOUS_VERSION }
            return PolicyChanges(
                added = compared.filter { it.key !in liveByKey },
                changed = compared.mapNotNull { after ->
                    liveByKey[after.key]?.takeIf { it.text != after.text }?.let { RuleChange(it, after) }
                },
                removed = live.filter { it.key !in draftKeys },
                kept = kept,
            )
        }
    }
}
