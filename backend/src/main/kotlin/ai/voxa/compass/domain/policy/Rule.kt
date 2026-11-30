package ai.voxa.compass.domain.policy

import java.util.UUID

/** Where a rule applies: one or more countries (all of them for a global rule) and, optionally, one contract type. */
data class Scope(val countries: List<String>, val contractType: String? = null) {
    constructor(country: String, contractType: String? = null) : this(listOf(country), contractType)

    init {
        require(countries.isNotEmpty()) { "A rule applies in at least one country" }
    }

    fun appliesIn(country: String): Boolean = country in countries
}

/** The fixed topics a rule belongs to; the web owns their labels. */
enum class RuleTopic {
    TIME_OFF,
    SICK_LEAVE,
    SCHEDULING,
    CONDUCT,
    SEPARATION,
    WELLBEING_PASS,
    OTHER,
    ;

    companion object {
        /** A code the model or an old row invents reads as [OTHER]. */
        fun fromCode(code: String?): RuleTopic = entries.find { it.name == code?.trim()?.uppercase() } ?: OTHER
    }
}

/**
 * What a newer file's rule replaces and what Changes vs live pairs up, within one country: the fixed topic, the
 * clause's subject (case and spacing ignored) and the contract type.
 */
data class RuleKey(val topic: RuleTopic, val subject: String, val contractType: String?)

/** Where a rule comes from: a file of the version, the previous version (kept at publish), or an Admin. */
enum class RuleOrigin { FILE, PREVIOUS_VERSION, ADMIN }

/**
 * A rule of a version. [subject] names the clause's detail within its [topic]. [sourceFile] is the name of the file it
 * was extracted from (absent when set by an Admin); rules kept from the previous version also carry [sourceFileId],
 * since that file is not one of the version's files.
 */
data class Rule(
    val subject: String,
    val scope: Scope,
    val text: String,
    val sourceFile: String?,
    val section: String? = null,
    val id: UUID = UUID.randomUUID(),
    val origin: RuleOrigin = RuleOrigin.FILE,
    val sourceFileId: UUID? = null,
    val topic: RuleTopic = RuleTopic.OTHER,
) {
    private val normalizedSubject: String get() = subject.trim().lowercase().replace(WHITESPACE, " ")

    /** How managers reach HR for sensitive cases, which the coverage gap check looks for, whatever its topic. */
    val isHrContact: Boolean get() = normalizedSubject == CoverageGap.HR_CONTACT_SUBJECT

    /** An HR contact always has the same key, so a file's contact replaces one set by an Admin. */
    val key: RuleKey get() = RuleKey(if (isHrContact) CoverageGap.HR_CONTACT_TOPIC else topic, normalizedSubject, scope.contractType)

    /** The same rule, limited to [countries]. */
    fun inCountries(countries: List<String>): Rule = copy(scope = scope.copy(countries = countries))

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}

data class RuleSet(val active: List<Rule>, val replaced: List<Rule>) {
    /** The most recent older rule that [rule] replaces in one of its countries, if any. */
    fun replacedBy(rule: Rule): Rule? =
        replaced.lastOrNull { old -> old.key == rule.key && old.scope.countries.any(rule.scope::appliesIn) }

    companion object {
        /**
         * Files must be in upload order. In each country, a later file's rules replace every earlier file's rule with
         * the same key. Rules of one file never replace each other: a file can have several clauses on one subject (a
         * period and its exceptions). [versionRules] (kept or set at publish) only fill keys the files leave uncovered.
         * A rule replaced in some of its countries stays active, limited to the others; [replaced] rules are limited
         * to the countries they were replaced in.
         */
        fun from(files: List<PolicyFile>, versionRules: List<Rule> = emptyList()): RuleSet {
            val fileRules = files.map { it.rules }
            val all = fileRules.flatten() + versionRules
            val activeIn = mutableMapOf<Rule, MutableSet<String>>()
            val replacedIn = mutableMapOf<Rule, MutableSet<String>>()
            all.flatMap { it.scope.countries }.distinct().forEach { country ->
                val active = LinkedHashMap<RuleKey, List<Rule>>()
                fileRules.forEach { rules ->
                    rules.filter { it.scope.appliesIn(country) }.groupBy { it.key }.forEach { (key, group) ->
                        active.put(key, group)?.forEach { replacedIn.getOrPut(it, ::mutableSetOf) += country }
                    }
                }
                versionRules.filter { it.scope.appliesIn(country) }.groupBy { it.key }
                    .forEach { (key, group) -> active.putIfAbsent(key, group) }
                active.values.flatten().forEach { activeIn.getOrPut(it, ::mutableSetOf) += country }
            }
            fun limited(rules: Map<Rule, Set<String>>) =
                all.mapNotNull { rule -> rules[rule]?.let { countries -> rule.inCountries(rule.scope.countries.filter(countries::contains)) } }
            return RuleSet(limited(activeIn), limited(replacedIn))
        }
    }
}
