package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverageGapTest {
    private val topic = CoverageGap.HR_CONTACT_TOPIC
    private val contact = "Open a confidential request at help.varanda.example/hr."

    private fun rule(topic: String, country: String, text: String = "text", contractType: String? = null) =
        Rule(topic, Scope(country, contractType), text, "handbook.pdf")

    @Test
    fun `no gap when every covered country has an HR contact`() {
        val draft = listOf(rule("vacation", "BR"), rule(topic, "BR"), rule("pto", "US"), rule(topic, "US"))

        assertNull(CoverageGap.find(draft, emptyList()))
    }

    @Test
    fun `no gap without rules`() {
        assertNull(CoverageGap.find(emptyList(), emptyList()))
    }

    @Test
    fun `countries without an HR contact are missing`() {
        val gap = CoverageGap.find(listOf(rule("vacation", "BR"), rule("pto", "US"), rule(topic, "US")), emptyList())!!

        assertEquals(setOf("BR"), gap.missingCountries)
        assertFalse(gap.canKeepPrevious)
        assertNull(gap.previousContact)
    }

    @Test
    fun `the previous version's contact can be kept when it covers every missing country`() {
        val previous = listOf(rule(topic, "BR", contact), rule(topic, "FR", contact), rule("vacation", "BR"))

        val gap = CoverageGap.find(listOf(rule("vacation", "BR"), rule("conges", "FR")), previous)!!

        assertTrue(gap.canKeepPrevious)
        assertEquals(contact, gap.previousContact)
    }

    @Test
    fun `a previous contact that misses a country cannot be kept`() {
        val gap = CoverageGap.find(listOf(rule("vacation", "BR"), rule("conges", "FR")), listOf(rule(topic, "BR", contact)))!!

        assertFalse(gap.canKeepPrevious)
        assertNull(gap.previousContact)
    }

    @Test
    fun `keeping the previous version copies its rules with their file`() {
        val fileId = UUID.randomUUID()
        val gap = CoverageGap.find(listOf(rule("vacation", "BR")), listOf(rule(topic, "BR", contact)))!!

        val kept = gap.rulesFor(GapFix.KeepPrevious) { fileId }.single()

        assertEquals(RuleOrigin.PREVIOUS_VERSION, kept.origin)
        assertEquals(fileId, kept.sourceFileId)
        assertEquals("handbook.pdf", kept.sourceFile)
        assertEquals(contact, kept.text)
        assertEquals(Scope("BR"), kept.scope)
    }

    @Test
    fun `keeping fails when there is nothing to keep`() {
        val gap = CoverageGap.find(listOf(rule("vacation", "BR")), emptyList())!!

        assertThrows<IllegalStateException> { gap.rulesFor(GapFix.KeepPrevious) { null } }
    }

    @Test
    fun `setting the contact adds an Admin rule per missing country`() {
        val gap = CoverageGap.find(listOf(rule("vacation", "BR"), rule("pto", "US")), emptyList())!!

        val rules = gap.rulesFor(GapFix.SetHere("#people-care")) { null }

        assertEquals(listOf("BR", "US"), rules.map { it.scope.country })
        assertTrue(rules.all { it.origin == RuleOrigin.ADMIN && it.topic == topic && it.text == "#people-care" && it.sourceFile == null })
    }

    @Test
    fun `a set contact must be filled and short`() {
        assertThrows<IllegalArgumentException> { GapFix.SetHere(" ") }
        assertThrows<IllegalArgumentException> { GapFix.SetHere("x".repeat(501)) }
    }
}
