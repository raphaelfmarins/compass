package ai.voxa.compass.domain.policy

import java.util.UUID

data class Scope(val country: String, val contractType: String? = null)

data class RuleKey(val topic: String, val scope: Scope)

data class Rule(
    val topic: String,
    val scope: Scope,
    val text: String,
    val sourceFile: String,
    val section: String? = null,
    val id: UUID = UUID.randomUUID(),
) {
    val key: RuleKey get() = RuleKey(topic, scope)
}

data class RuleSet(val active: List<Rule>, val replaced: List<Rule>) {
    /** The most recent older rule that [rule] replaces, if any. */
    fun replacedBy(rule: Rule): Rule? = replaced.lastOrNull { it.key == rule.key }

    companion object {
        /** Files must be in upload order: a later file's rule replaces an earlier one for the same topic and scope. */
        fun from(files: List<PolicyFile>): RuleSet {
            val active = LinkedHashMap<RuleKey, Rule>()
            val replaced = mutableListOf<Rule>()
            files.flatMap { it.rules }.forEach { rule ->
                active.put(rule.key, rule)?.let(replaced::add)
            }
            return RuleSet(active.values.toList(), replaced)
        }
    }
}
