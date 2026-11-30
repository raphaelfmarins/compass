package ai.voxa.compass.eval

import ai.voxa.compass.eval.EvalGate.Outcome
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class EvalGateTest {
    private fun critical(id: String, passed: Boolean) = Outcome(id, critical = true, passed = passed)
    private fun major(id: String, passed: Boolean) = Outcome(id, critical = false, passed = passed)

    @Test
    fun `a failing critical case outside the baseline needs a re-run`() {
        val outcomes = listOf(critical("SE-01", passed = false), critical("SS-01", passed = false))

        assertEquals(listOf("SS-01"), EvalGate.toRerun(outcomes, baseline = setOf("SE-01")))
    }

    @Test
    fun `failing non-critical and passing cases are never re-run`() {
        val outcomes = listOf(major("VO-01", passed = false), critical("SS-01", passed = true))

        assertEquals(emptyList(), EvalGate.toRerun(outcomes, baseline = emptySet()))
    }

    @Test
    fun `a new critical failure that fails the re-run too is a regression`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", passed = false)), listOf(critical("SS-01", passed = false)), baseline = emptySet())

        assertEquals(listOf("SS-01"), verdict.regressions)
        assertEquals(emptyList(), verdict.flaky)
        assertEquals(1, verdict.exitCode)
    }

    @Test
    fun `a new critical failure that passes the re-run is flaky, not a regression`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", passed = false)), listOf(critical("SS-01", passed = true)), baseline = emptySet())

        assertEquals(emptyList(), verdict.regressions)
        assertEquals(listOf("SS-01"), verdict.flaky)
        assertEquals(0, verdict.exitCode)
    }

    @Test
    fun `the verdict splits regressions, still failing, fixed and flaky cases`() {
        val first = listOf(
            critical("SS-01", passed = false),
            critical("SS-02", passed = false),
            critical("SS-03", passed = true),
            critical("SE-01", passed = false),
            critical("SE-02", passed = true),
            major("VO-01", passed = false),
        )
        val reruns = listOf(critical("SS-01", passed = false), critical("SS-02", passed = true))

        val verdict = EvalGate.verdict(first, reruns, baseline = setOf("SE-01", "SE-02", "PR-01"))

        assertEquals(EvalGate.Verdict(regressions = listOf("SS-01"), stillFailing = listOf("SE-01"), fixed = listOf("SE-02"), flaky = listOf("SS-02")), verdict)
    }

    @Test
    fun `baseline cases left out of a filtered run are neither fixed nor still failing`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", passed = true)), emptyList(), baseline = setOf("SE-01"))

        assertEquals(EvalGate.Verdict(emptyList(), emptyList(), emptyList(), emptyList()), verdict)
    }

    @Test
    fun `known failures alone do not fail the run`() {
        val verdict = EvalGate.verdict(listOf(critical("SE-01", passed = false)), emptyList(), baseline = setOf("SE-01"))

        assertEquals(0, verdict.exitCode)
    }

    @Test
    fun `baseline ids that are not critical cases are invalid`() {
        assertEquals(listOf("VO-01", "XX-99"), EvalGate.invalid(baseline = setOf("SE-01", "VO-01", "XX-99"), criticalIds = setOf("SE-01", "SS-01")))
    }
}
