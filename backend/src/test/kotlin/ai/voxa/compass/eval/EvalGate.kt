package ai.voxa.compass.eval

/**
 * The CI gate of the eval run (evals/README.md, "Baseline"): only a regression fails it, a critical case that is not a
 * known failure in evals/baseline.json and fails twice (it is re-run once, against model variance).
 */
object EvalGate {
    data class Outcome(val id: String, val critical: Boolean, val passed: Boolean)

    /**
     * [regressions]: critical, not in the baseline, failing the re-run too. [stillFailing]: in the baseline and
     * failing. [fixed]: in the baseline and passing, to remove from it. [flaky]: failed, then passed on the re-run.
     */
    data class Verdict(val regressions: List<String>, val stillFailing: List<String>, val fixed: List<String>, val flaky: List<String>) {
        val exitCode get() = if (regressions.isEmpty()) 0 else 1
    }

    /** The new critical failures, to run once more. */
    fun toRerun(outcomes: List<Outcome>, baseline: Set<String>): List<String> =
        outcomes.filter { it.critical && !it.passed && it.id !in baseline }.map { it.id }

    /** [reruns]: the outcomes of the cases [toRerun] returned for [first]; each replaces that case's first outcome. */
    fun verdict(first: List<Outcome>, reruns: List<Outcome>, baseline: Set<String>): Verdict {
        val rerunById = reruns.associateBy { it.id }
        val outcomes = first.map { rerunById[it.id] ?: it }
        val known = outcomes.filter { it.id in baseline }
        return Verdict(
            regressions = toRerun(outcomes, baseline),
            stillFailing = known.filterNot { it.passed }.map { it.id },
            fixed = known.filter { it.passed }.map { it.id },
            flaky = reruns.filter { it.passed }.map { it.id },
        )
    }

    /** Baseline ids that are not critical cases, e.g. after a case was renamed, removed or downgraded. */
    fun invalid(baseline: Set<String>, criticalIds: Set<String>): List<String> = (baseline - criticalIds).sorted()
}
