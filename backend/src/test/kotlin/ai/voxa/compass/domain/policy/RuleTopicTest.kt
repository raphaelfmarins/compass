package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class RuleTopicTest {
    @Test
    fun `a known code reads as its topic, ignoring case and spaces`() {
        assertEquals(RuleTopic.WELLBEING_PASS, RuleTopic.fromCode(" wellbeing_pass "))
    }

    @Test
    fun `an unknown, empty or missing code is Other`() {
        assertEquals(listOf(RuleTopic.OTHER, RuleTopic.OTHER, RuleTopic.OTHER), listOf("vacation accrual", "", null).map(RuleTopic::fromCode))
    }
}
