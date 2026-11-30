package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.situation.SmallTalk
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadingSmallTalkTest {
    @Test
    fun `a message read as a situation is not small talk`() {
        assertNull(Reading().smallTalkIn("Obrigado"))
    }

    @Test
    fun `small talk is what the reading says`() {
        assertEquals(SmallTalk.ACKNOWLEDGEMENT, Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT).smallTalkIn("Obrigado!"))
        assertEquals(SmallTalk.INTRODUCTION, Reading(smallTalk = SmallTalk.INTRODUCTION).smallTalkIn("O que você consegue fazer?"))
        assertEquals(SmallTalk.OFF_TOPIC, Reading(smallTalk = SmallTalk.OFF_TOPIC).smallTalkIn("Qual a capital da França?"))
    }

    @Test
    fun `an acknowledgement that asks something is answered as a situation`() {
        assertNull(Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT).smallTalkIn("Obrigado! E se forem 20 dias?"))
        assertNull(Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT).smallTalkIn("Merci. Et pour Sarah ?"))
    }

    @Test
    fun `a greeting or other message read as sensitive is a situation, thanks in a sensitive conversation are not`() {
        assertNull(Reading(smallTalk = SmallTalk.INTRODUCTION, sensitive = true).smallTalkIn("Hi, Ana told me her manager harassed her"))
        assertNull(Reading(smallTalk = SmallTalk.OFF_TOPIC, sensitive = true).smallTalkIn("Someone threatened me"))
        assertEquals(SmallTalk.ACKNOWLEDGEMENT, Reading(smallTalk = SmallTalk.ACKNOWLEDGEMENT, sensitive = true).smallTalkIn("Obrigado"))
    }
}
