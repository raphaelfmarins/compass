package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverageGapTest {
    private val topic = CoverageGap.HR_CONTACT_SUBJECT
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
    fun `setting the contact adds one Admin rule for every missing country`() {
        val gap = CoverageGap.find(listOf(rule("vacation", "BR"), rule("pto", "US")), emptyList())!!

        val rule = gap.rulesFor(GapFix.SetHere("#people-care")) { null }.single()

        assertEquals(Scope(listOf("BR", "US")), rule.scope)
        assertEquals(RuleTopic.CONDUCT, rule.topic)
        assertTrue(rule.isHrContact && rule.origin == RuleOrigin.ADMIN && rule.text == "#people-care" && rule.sourceFile == null)
    }

    @Test
    fun `a global HR contact covers every country it lists, whatever its topic or the subject's case`() {
        val global = Rule("HR contact for  sensitive cases", Scope(listOf("BR", "FR", "US")), contact, "global.pdf", topic = RuleTopic.OTHER)

        assertNull(CoverageGap.find(listOf(global, rule("vacation", "BR"), rule("conges", "FR")), emptyList()))
        assertEquals(setOf("DE"), CoverageGap.find(listOf(global, rule("urlaub", "DE")), emptyList())?.missingCountries)
    }

    @Test
    fun `keeping a previous global contact keeps it only in the missing countries`() {
        val previous = Rule(topic, Scope(listOf("BR", "FR", "US")), contact, "global.pdf")
        val draft = listOf(rule("vacation", "BR"), rule("pto", "US"), rule(topic, "US"))

        val gap = CoverageGap.find(draft, listOf(previous))!!

        assertTrue(gap.canKeepPrevious)
        assertEquals(listOf(Scope("BR")), gap.rulesFor(GapFix.KeepPrevious) { null }.map { it.scope })
    }

    @Test
    fun `a set contact must be filled and short`() {
        assertThrows<IllegalArgumentException> { GapFix.SetHere(" ") }
        assertThrows<IllegalArgumentException> { GapFix.SetHere("x".repeat(501)) }
    }
}
