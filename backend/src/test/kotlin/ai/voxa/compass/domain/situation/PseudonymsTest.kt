package ai.voxa.compass.domain.situation

import ai.voxa.compass.domain.policy.TextScreening
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PseudonymsTest {
    private val text = "Carla Mendes told me Carla needs help. Call her at +55 11 91234-5678 or carla@mail.example. Carlan is someone else."

    @Test
    fun `hides names and contact details, and reveals them back`() {
        val pseudonyms = Pseudonyms().with(listOf("Carla Mendes", "Carla"), text)

        val hidden = pseudonyms.hide(text)

        assertEquals("[[P1]] told me [[P2]] needs help. Call her at [[C2]] or [[C1]]. Carlan is someone else.", hidden)
        assertEquals(text, pseudonyms.reveal(hidden))
    }

    @Test
    fun `keeps existing placeholders and numbers new ones after them`() {
        val first = Pseudonyms().with(listOf("Marcos"))
        val next = first.with(listOf("Marcos", "Paula"))

        assertEquals(mapOf("[[P1]]" to "Marcos", "[[P2]]" to "Paula"), next.entries)
        assertEquals(first.hide("Marcos"), next.hide("Marcos"))
    }

    @Test
    fun `skips values that could break stored text and short or blank names`() {
        val pseudonyms = Pseudonyms().with(listOf("A", " ", "Jo\"hn", "[[P9]]", "{x}"))

        assertTrue(pseudonyms.entries.isEmpty())
    }

    @Test
    fun `dates and short numbers are not phone numbers`() {
        val pseudonyms = Pseudonyms().with(emptyList(), "From 2026-12-01 to 2026-12-24, 3 weeks, order 12345")

        assertTrue(pseudonyms.entries.isEmpty())
    }

    @Test
    fun `hides names inside JSON without breaking it`() {
        val pseudonyms = Pseudonyms().with(listOf("Léa Martin"))

        val hidden = pseudonyms.hide("""{"verdict":"Léa Martin can go","person":"Léa Martin"}""")

        assertFalse(hidden.contains("Léa"))
        assertEquals("""{"verdict":"[[P1]] can go","person":"[[P1]]"}""", hidden)
    }

    @Test
    fun `link safety removes unsafe links only`() {
        val links = LinkSafety(listOf("https://evil.example/path"))

        assertEquals("See and https://good.example/a", links.clean("See https://evil.example/other and https://good.example/a"))
        assertTrue(links.isSafe("https://good.example"))
        assertFalse(links.isSafe("http://EVIL.example."))
        assertTrue(links.isSafe("not a link"))
        assertEquals("evil.example", TextScreening.host("https://evil.example/path"))
    }
}
