package ai.voxa.compass.eval

import ai.voxa.compass.eval.EvalGate.Outcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EvalGateTest {
    private fun critical(id: String, vararg attempts: Boolean) = Outcome(id, critical = true, attempts = attempts.toList())
    private fun major(id: String, vararg attempts: Boolean) = Outcome(id, critical = false, attempts = attempts.toList())

    @Test
    fun `a failing critical case outside the baseline is repeated`() {
        val outcomes = listOf(critical("SE-01", false), critical("SS-01", false))

        assertEquals(listOf("SS-01"), EvalGate.toRepeat(outcomes, baseline = setOf("SE-01"), repeats = 3))
    }

    @Test
    fun `a passing baseline case is repeated before it counts as fixed`() {
        val outcomes = listOf(critical("SE-01", true), critical("SE-02", false))

        assertEquals(listOf("SE-01"), EvalGate.toRepeat(outcomes, baseline = setOf("SE-01", "SE-02"), repeats = 3))
    }

    @Test
    fun `failing non-critical and passing new cases are never repeated`() {
        val outcomes = listOf(major("VO-01", false), critical("SS-01", true))

        assertEquals(emptyList(), EvalGate.toRepeat(outcomes, baseline = emptySet(), repeats = 3))
    }

    @Test
    fun `a case stops repeating once a majority of its repetitions agree`() {
        val outcomes = listOf(critical("SS-01", false, false), critical("SS-02", false, true), critical("SE-01", true, true), critical("SE-02", true, false))

        assertEquals(listOf("SS-02", "SE-02"), EvalGate.toRepeat(outcomes, baseline = setOf("SE-01", "SE-02"), repeats = 3))
    }

    @Test
    fun `repeating until nothing is left settles every case in question by majority`() {
        // SS-01's fourth run must never happen: repetitions stop at the repetition count.
        val runs = mapOf("SS-01" to listOf(false, true, false, true), "SS-02" to listOf(false, true, true), "SE-01" to listOf(true, false, true))
        val attempts = runs.mapValues { (_, results) -> listOf(results.first()) }.toMutableMap()
        fun outcomes() = attempts.map { (id, results) -> critical(id, *results.toBooleanArray()) }

        repeat(10) {
            EvalGate.toRepeat(outcomes(), baseline = setOf("SE-01"), repeats = 3).forEach { id ->
                attempts[id] = attempts.getValue(id) + runs.getValue(id)[attempts.getValue(id).size]
            }
        }

        assertEquals(mapOf("SS-01" to listOf(false, true, false), "SS-02" to listOf(false, true, true), "SE-01" to listOf(true, false, true)), attempts)
        val verdict = EvalGate.verdict(outcomes(), baseline = setOf("SE-01"), repeats = 3)
        assertEquals(EvalGate.Verdict(listOf("SS-01"), emptyList(), listOf("SE-01"), listOf("SS-02"), attempts), verdict)
    }

    @Test
    fun `a case is never repeated beyond the repetition count`() {
        val outcomes = listOf(critical("SS-01", false, true, true, false))

        assertEquals(emptyList(), EvalGate.toRepeat(outcomes, baseline = emptySet(), repeats = 4))
    }

    @Test
    fun `a single repetition repeats nothing`() {
        assertEquals(emptyList(), EvalGate.toRepeat(listOf(critical("SS-01", false)), baseline = emptySet(), repeats = 1))
    }

    @Test
    fun `a new critical failure in 2 of 3 repetitions is a regression`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", false, true, false)), baseline = emptySet(), repeats = 3)

        assertEquals(listOf("SS-01"), verdict.regressions)
        assertEquals(emptyList(), verdict.flaky)
        assertEquals(1, verdict.exitCode)
    }

    @Test
    fun `a new critical failure in 1 of 3 repetitions is flaky, not a regression`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", false, true, true)), baseline = emptySet(), repeats = 3)

        assertEquals(emptyList(), verdict.regressions)
        assertEquals(listOf("SS-01"), verdict.flaky)
        assertEquals(0, verdict.exitCode)
    }

    @Test
    fun `a baseline case passing 2 of 3 repetitions is fixed`() {
        val verdict = EvalGate.verdict(listOf(critical("SE-01", true, false, true)), baseline = setOf("SE-01"), repeats = 3)

        assertEquals(listOf("SE-01"), verdict.fixed)
        assertEquals(emptyList(), verdict.stillFailing)
    }

    @Test
    fun `a baseline case passing only 1 of 3 repetitions is still failing`() {
        val verdict = EvalGate.verdict(listOf(critical("SE-01", true, false, false)), baseline = setOf("SE-01"), repeats = 3)

        assertEquals(emptyList(), verdict.fixed)
        assertEquals(listOf("SE-01"), verdict.stillFailing)
    }

    @Test
    fun `the verdict splits regressions, still failing, fixed and flaky cases and records repeated attempts`() {
        val outcomes = listOf(
            critical("SS-01", false, false),
            critical("SS-02", false, true, true),
            critical("SS-03", true),
            critical("SE-01", false),
            critical("SE-02", true, true),
            major("VO-01", false),
        )

        val verdict = EvalGate.verdict(outcomes, baseline = setOf("SE-01", "SE-02", "PR-01"), repeats = 3)

        val attempts = mapOf("SS-01" to listOf(false, false), "SS-02" to listOf(false, true, true), "SE-02" to listOf(true, true))
        assertEquals(EvalGate.Verdict(listOf("SS-01"), listOf("SE-01"), listOf("SE-02"), listOf("SS-02"), attempts), verdict)
    }

    @Test
    fun `with an even repetition count a tie is neither a regression nor fixed`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", false, true, true, false), critical("SE-01", true, false, false, true)), baseline = setOf("SE-01"), repeats = 4)

        assertEquals(EvalGate.Verdict(emptyList(), listOf("SE-01"), emptyList(), listOf("SS-01"), verdict.attempts), verdict)
    }

    @Test
    fun `with two repetitions a new failure must fail both to be a regression`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", false, false), critical("SS-02", false, true)), baseline = emptySet(), repeats = 2)

        assertEquals(listOf("SS-01"), verdict.regressions)
        assertEquals(listOf("SS-02"), verdict.flaky)
    }

    @Test
    fun `an outcome without attempts is rejected`() {
        assertFailsWith<IllegalArgumentException> { major("VO-01") }
    }

    @Test
    fun `baseline cases left out of a filtered run are neither fixed nor still failing`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", true)), baseline = setOf("SE-01"), repeats = 3)

        assertEquals(EvalGate.Verdict(emptyList(), emptyList(), emptyList(), emptyList(), emptyMap()), verdict)
    }

    @Test
    fun `known failures alone do not fail the run`() {
        val verdict = EvalGate.verdict(listOf(critical("SE-01", false)), baseline = setOf("SE-01"), repeats = 3)

        assertEquals(0, verdict.exitCode)
    }

    @Test
    fun `baseline ids that are not critical cases are invalid`() {
        assertEquals(listOf("VO-01", "XX-99"), EvalGate.invalid(baseline = setOf("SE-01", "VO-01", "XX-99"), criticalIds = setOf("SE-01", "SS-01")))
    }

    @Test
    fun `the repetition count defaults to 3`() {
        assertEquals(3, EvalGate.repeats(null))
        assertEquals(3, EvalGate.repeats(" "))
    }

    @Test
    fun `the repetition count is read from its value`() {
        assertEquals(5, EvalGate.repeats("5"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["0", "-1", "three", "2.5"])
    fun `an invalid repetition count is rejected`(value: String) {
        assertFailsWith<IllegalArgumentException> { EvalGate.repeats(value) }
    }
}
