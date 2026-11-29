package ai.voxa.compass.domain.policy

import java.util.UUID

data class Scope(val country: String, val contractType: String? = null)

data class RuleKey(val topic: String, val scope: Scope)

/** Where a rule comes from: a file of the version, the previous version (kept at publish), or an Admin. */
enum class RuleOrigin { FILE, PREVIOUS_VERSION, ADMIN }

/**
 * A rule of a version. [sourceFile] is the name of the file it was extracted from (absent when set by an Admin);
 * rules kept from the previous version also carry [sourceFileId], since that file is not one of the version's files.
 */
data class Rule(
    val topic: String,
    val scope: Scope,
    val text: String,
    val sourceFile: String?,
    val section: String? = null,
    val id: UUID = UUID.randomUUID(),
    val origin: RuleOrigin = RuleOrigin.FILE,
    val sourceFileId: UUID? = null,
) {
    val key: RuleKey get() = RuleKey(topic, scope)
}

data class RuleSet(val active: List<Rule>, val replaced: List<Rule>) {
    /** The most recent older rule that [rule] replaces, if any. */
    fun replacedBy(rule: Rule): Rule? = replaced.lastOrNull { it.key == rule.key }

    companion object {
        /**
         * Files must be in upload order: a later file's rules replace every earlier file's rule for the same topic and
         * scope. Rules of one file never replace each other: a file can have several clauses on one topic (a period
         * and its exceptions). [versionRules] (kept or set at publish) only fill topic and scope pairs the files leave
         * uncovered.
         */
        fun from(files: List<PolicyFile>, versionRules: List<Rule> = emptyList()): RuleSet {
            val active = LinkedHashMap<RuleKey, List<Rule>>()
            val replaced = mutableListOf<Rule>()
            files.forEach { file ->
                file.rules.groupBy { it.key }.forEach { (key, rules) ->
                    active.put(key, rules)?.let(replaced::addAll)
                }
            }
            versionRules.groupBy { it.key }.forEach { (key, rules) -> active.putIfAbsent(key, rules) }
            return RuleSet(active.values.flatten(), replaced)
        }
    }
}
