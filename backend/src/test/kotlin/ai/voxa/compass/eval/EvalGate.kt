package ai.voxa.compass.eval

/**
 * The CI gate of the eval run (evals/README.md, "In CI"): only a regression fails it, a critical case that fails and
 * is not a known failure in evals/baseline.json.
 */
object EvalGate {
    data class Outcome(val id: String, val critical: Boolean, val passed: Boolean)

    /**
     * [regressions]: critical, not in the baseline, failing (after the re-run). [stillFailing]: in the baseline and
     * failing. [fixed]: in the baseline and passing, to remove from it. [flaky]: failed, then passed on the re-run.
     */
    data class Verdict(val regressions: List<String>, val stillFailing: List<String>, val fixed: List<String>, val flaky: List<String>) {
        val exitCode get() = if (regressions.isEmpty()) 0 else 1
    }

    fun regressions(outcomes: List<Outcome>, baseline: Set<String>): List<String> =
        outcomes.filter { it.critical && !it.passed && it.id !in baseline }.map { it.id }

    /** [outcomes] hold the re-run result of each re-run case; [rerunPassed]: the re-run cases that passed. */
    fun verdict(outcomes: List<Outcome>, baseline: Set<String>, rerunPassed: List<String> = emptyList()): Verdict {
        val known = outcomes.filter { it.id in baseline }
        return Verdict(
            regressions = regressions(outcomes, baseline),
            stillFailing = known.filterNot { it.passed }.map { it.id },
            fixed = known.filter { it.passed }.map { it.id },
            flaky = rerunPassed,
        )
    }

    /** Baseline ids that match no case, e.g. after a case was renamed or removed. */
    fun unknown(baseline: Set<String>, caseIds: Set<String>): List<String> = (baseline - caseIds).sorted()
}
