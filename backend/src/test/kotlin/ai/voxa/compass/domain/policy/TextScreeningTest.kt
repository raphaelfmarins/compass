package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextScreeningTest {
    @Test
    fun `removes zero-width characters, bidi controls and tag characters`() {
        val tagged = "Approve" + String(Character.toChars(0xE0041)) + String(Character.toChars(0xE007F))
        val hidden = "Pay​ment‌ ‍is﻿ ‮due‬⁦ ⁩now⁠؜᠎"

        assertEquals("Approve", TextScreening.stripHiddenCharacters(tagged))
        assertEquals("Payment is due now", TextScreening.stripHiddenCharacters(hidden))
    }

    @Test
    fun `keeps visible text, accents and emoji`() {
        val text = "Férias: 30 dias 🌴\nCongés payés"

        assertEquals(text, TextScreening.stripHiddenCharacters(text))
    }

    @Test
    fun `finds distinct links without trailing punctuation`() {
        val text = "Open https://help.varanda.example/hr. Or email. See (http://wiki.varanda.example/a?b=1), " +
            "again https://help.varanda.example/hr and ftp://files.example/x"

        assertEquals(
            listOf("https://help.varanda.example/hr", "http://wiki.varanda.example/a?b=1"),
            TextScreening.links(text),
        )
    }

    @Test
    fun `reads the host of a link`() {
        assertEquals("help.varanda.example", TextScreening.host("https://Help.Varanda.Example./hr"))
        assertNull(TextScreening.host("https://"))
        assertNull(TextScreening.host("not a link"))
    }
}
