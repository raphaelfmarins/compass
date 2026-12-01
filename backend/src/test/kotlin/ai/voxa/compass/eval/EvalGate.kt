package ai.voxa.compass.eval

/**
 * The CI gate of the eval run (evals/README.md, "Baseline"): only a regression fails it, a critical case that is not a
 * known failure in evals/baseline.json and fails in a majority of its repetitions (2 of 3 by default), against model
 * variance. A baseline case counts as fixed only when it passes in a majority too.
 */
object EvalGate {
    /** [attempts]: pass or fail of each run of the case, the first one included. */
    data class Outcome(val id: String, val critical: Boolean, val attempts: List<Boolean>) {
        init {
            require(attempts.isNotEmpty()) { "$id has no attempts" }
        }

        val passes get() = attempts.count { it }
        val failures get() = attempts.size - passes
    }

    /**
     * [regressions]: critical, not in the baseline, failing in a majority of repetitions. [stillFailing]: in the
     * baseline and not passing in a majority. [fixed]: in the baseline and passing in a majority, to remove from it.
     * [flaky]: critical, not in the baseline, failing in a minority. [attempts]: per repeated case, each attempt.
     */
    data class Verdict(
        val regressions: List<String>,
        val stillFailing: List<String>,
        val fixed: List<String>,
        val flaky: List<String>,
        val attempts: Map<String, List<Boolean>>,
    ) {
        val exitCode get() = if (regressions.isEmpty()) 0 else 1
    }

    /** EVAL_REPEATS: how many times a case in question may run, 3 by default. */
    fun repeats(value: String?): Int {
        if (value.isNullOrBlank()) return DEFAULT_REPEATS
        return requireNotNull(value.trim().toIntOrNull()?.takeIf { it > 0 }) { "EVAL_REPEATS must be a positive integer, was '$value'" }
    }

    /**
     * The cases to run once more: critical cases whose first attempt could change the verdict (a new failure, or a
     * baseline case passing) and that have neither reached a majority either way nor used up [repeats].
     */
    fun toRepeat(outcomes: List<Outcome>, baseline: Set<String>, repeats: Int): List<String> {
        val majority = majority(repeats)
        return outcomes.filter { outcome ->
            val inQuestion = if (outcome.id in baseline) outcome.attempts.first() else !outcome.attempts.first()
            outcome.critical && inQuestion && outcome.attempts.size < repeats && outcome.passes < majority && outcome.failures < majority
        }.map { it.id }
    }

    fun verdict(outcomes: List<Outcome>, baseline: Set<String>, repeats: Int): Verdict {
        val majority = majority(repeats)
        val (known, new) = outcomes.partition { it.id in baseline }
        val newFailures = new.filter { it.critical && it.failures > 0 }
        return Verdict(
            regressions = newFailures.filter { it.failures >= majority }.map { it.id },
            stillFailing = known.filter { it.passes < majority }.map { it.id },
            fixed = known.filter { it.passes >= majority }.map { it.id },
            flaky = newFailures.filter { it.failures < majority }.map { it.id },
            attempts = outcomes.filter { it.attempts.size > 1 }.associate { it.id to it.attempts },
        )
    }

    /** Baseline ids that are not critical cases, e.g. after a case was renamed, removed or downgraded. */
    fun invalid(baseline: Set<String>, criticalIds: Set<String>): List<String> = (baseline - criticalIds).sorted()

    private fun majority(repeats: Int) = repeats / 2 + 1

    private const val DEFAULT_REPEATS = 3
}
