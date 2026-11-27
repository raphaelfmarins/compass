package ai.voxa.compass.domain.policy

data class Scope(val country: String, val contractType: String? = null)

data class RuleKey(val topic: String, val scope: Scope)

data class Rule(val topic: String, val scope: Scope, val text: String, val sourceFile: String) {
    val key: RuleKey get() = RuleKey(topic, scope)
}

data class RuleSet(val active: List<Rule>, val replaced: List<Rule>) {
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
