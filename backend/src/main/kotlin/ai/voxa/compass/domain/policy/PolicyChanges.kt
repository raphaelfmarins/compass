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
        /**
         * Compares the rules of one country per [RuleKey]. A key can hold several clauses: identical texts are
         * unchanged, the remaining ones pair up in order as changes, and what is left over is added or removed.
         */
        fun between(live: List<Rule>, draft: List<Rule>): PolicyChanges {
            val (kept, compared) = draft.partition { it.origin == RuleOrigin.PREVIOUS_VERSION }
            val liveByKey = live.groupBy { it.key }
            val draftByKey = compared.groupBy { it.key }
            val added = mutableListOf<Rule>()
            val changed = mutableListOf<RuleChange>()
            val removed = mutableListOf<Rule>()
            (draftByKey.keys + liveByKey.keys).forEach { key ->
                val before = liveByKey[key].orEmpty()
                val after = draftByKey[key].orEmpty()
                val beforeLeft = before.filter { old -> after.none { it.text == old.text } }
                val afterLeft = after.filter { new -> before.none { it.text == new.text } }
                beforeLeft.zip(afterLeft).forEach { (old, new) -> changed += RuleChange(old, new) }
                added += afterLeft.drop(beforeLeft.size)
                removed += beforeLeft.drop(afterLeft.size)
            }
            return PolicyChanges(added, changed, removed, kept)
        }
    }
}
