package ai.voxa.compass.eval

import ai.voxa.compass.eval.EvalGate.Outcome
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class EvalGateTest {
    private fun critical(id: String, passed: Boolean) = Outcome(id, critical = true, passed = passed)
    private fun major(id: String, passed: Boolean) = Outcome(id, critical = false, passed = passed)

    @Test
    fun `a failing critical case outside the baseline is a regression`() {
        val outcomes = listOf(critical("SE-01", passed = false), critical("SS-01", passed = false))

        assertEquals(listOf("SS-01"), EvalGate.regressions(outcomes, baseline = setOf("SE-01")))
    }

    @Test
    fun `failing non-critical and passing cases are never regressions`() {
        val outcomes = listOf(major("VO-01", passed = false), critical("SS-01", passed = true))

        assertEquals(emptyList(), EvalGate.regressions(outcomes, baseline = emptySet()))
    }

    @Test
    fun `the verdict splits regressions, still failing and fixed baseline cases`() {
        val outcomes = listOf(
            critical("SS-01", passed = false),
            critical("SE-01", passed = false),
            critical("SE-02", passed = true),
            critical("AC-01", passed = true),
        )

        val verdict = EvalGate.verdict(outcomes, baseline = setOf("SE-01", "SE-02", "PR-01"))

        assertEquals(listOf("SS-01"), verdict.regressions)
        assertEquals(listOf("SE-01"), verdict.stillFailing)
        assertEquals(listOf("SE-02"), verdict.fixed)
    }

    @Test
    fun `baseline cases left out of a filtered run are neither fixed nor still failing`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", passed = true)), baseline = setOf("SE-01"))

        assertEquals(EvalGate.Verdict(emptyList(), emptyList(), emptyList(), emptyList()), verdict)
    }

    @Test
    fun `cases that failed and then passed on the re-run are reported as flaky, not as regressions`() {
        val verdict = EvalGate.verdict(listOf(critical("SS-01", passed = true)), baseline = emptySet(), rerunPassed = listOf("SS-01"))

        assertEquals(emptyList(), verdict.regressions)
        assertEquals(listOf("SS-01"), verdict.flaky)
    }

    @Test
    fun `the run fails only on regressions`() {
        assertEquals(0, EvalGate.Verdict(emptyList(), listOf("SE-01"), listOf("SE-02"), listOf("SS-02")).exitCode)
        assertEquals(1, EvalGate.Verdict(listOf("SS-01"), emptyList(), emptyList(), emptyList()).exitCode)
    }

    @Test
    fun `baseline ids that match no case are unknown`() {
        assertEquals(listOf("XX-99"), EvalGate.unknown(baseline = setOf("SE-01", "XX-99"), caseIds = setOf("SE-01", "SS-01")))
    }
}
