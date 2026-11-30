package ai.voxa.compass.domain.policy

import java.util.UUID

/**
 * A rule as the Admin reads it. Extraction before prompt v5 returned a rule of a global policy once per country, so
 * [copies] with the same origin, source, section, topic, subject, contract type and text are one rule for [countries].
 */
data class SharedRule(val copies: List<Rule>) {
    init {
        require(copies.isNotEmpty()) { "A shared rule needs at least one copy" }
    }

    val rule: Rule get() = copies.first()

    val countries: List<String> get() = copies.flatMap { it.scope.countries }.distinct().sorted()

    /** No country means any country. */
    fun appliesIn(country: String?): Boolean = country == null || country in countries

    companion object {
        /** Groups per-country copies, in first-seen order. */
        fun of(rules: List<Rule>): List<SharedRule> = rules.groupBy { it.sharedKey }.values.map(::SharedRule)
    }
}

/** A change against live as the Admin reads it: the per-country changes of a shared rule, merged. */
data class SharedChange(val kind: Kind, val before: Rule?, val after: Rule?, val countries: List<String>) {
    enum class Kind { ADDED, CHANGED, REMOVED, KEPT }

    val topic: RuleTopic get() = (after ?: before!!).topic

    companion object {
        /**
         * Merges the changes of each country, by kind then first-seen order. [countries] follow [byCountry]'s order,
         * and [before] and [after] are the first country's copies.
         */
        fun of(byCountry: Map<String, PolicyChanges>): List<SharedChange> = Kind.entries.flatMap { kind ->
            byCountry.flatMap { (country, changes) -> changes.of(kind).map { (before, after) -> Triple(before, after, country) } }
                .groupBy { (before, after) -> before?.sharedKey to after?.sharedKey }
                .values.map { copies ->
                    val (before, after) = copies.first()
                    SharedChange(kind, before, after, copies.map { it.third }.distinct())
                }
        }

        private fun PolicyChanges.of(kind: Kind): List<Pair<Rule?, Rule?>> = when (kind) {
            Kind.ADDED -> added.map { null to it }
            Kind.CHANGED -> changed.map { it.before to it.after }
            Kind.REMOVED -> removed.map { it to null }
            Kind.KEPT -> kept.map { null to it }
        }
    }
}

private data class SharedKey(
    val origin: RuleOrigin,
    val sourceFile: String?,
    val sourceFileId: UUID?,
    val section: String?,
    val topic: RuleTopic,
    val subject: String,
    val contractType: String?,
    val text: String,
)

private val Rule.sharedKey get() = SharedKey(origin, sourceFile, sourceFileId, section, topic, subject, scope.contractType, text)
