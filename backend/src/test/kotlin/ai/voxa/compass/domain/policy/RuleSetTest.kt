package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class RuleSetTest {
    private val brazil = Scope("BR")

    @Test
    fun `rule from the most recently uploaded file wins and the older one is kept as replaced`() {
        val older = Rule("vacation", brazil, "30 days", "handbook.pdf")
        val newer = Rule("vacation", brazil, "20 days", "addendum.pdf")
        val files = listOf(processed("handbook.pdf", older), processed("addendum.pdf", newer))

        val rules = RuleSet.from(files)

        assertEquals(listOf(newer), rules.active)
        assertEquals(listOf(older), rules.replaced)
        assertEquals(older, rules.replacedBy(newer))
        assertEquals(null, rules.replacedBy(Rule("parking", brazil, "free", "addendum.pdf")))
    }

    @Test
    fun `rules with the same topic but different scope do not replace each other`() {
        val clt = Rule("overtime", Scope("BR", "CLT"), "50%", "a.pdf")
        val pj = Rule("overtime", Scope("BR", "PJ"), "none", "b.pdf")
        val general = Rule("overtime", brazil, "ask HR", "b.pdf")

        val rules = RuleSet.from(listOf(processed("a.pdf", clt), processed("b.pdf", pj, general)))

        assertEquals(listOf(clt, pj, general), rules.active)
        assertEquals(emptyList(), rules.replaced)
    }

    @Test
    fun `clauses of one file on the same topic are all kept, and a newer file replaces all of them`() {
        val period = Rule("blackout", Scope("US"), "No PTO from Nov 15 to Jan 5.", "pto.md", "5.1")
        val exception = Rule("blackout", Scope("US"), "Managers may approve up to 3 days.", "pto.md", "5.2")
        val newer = Rule("blackout", Scope("US"), "No PTO from Dec 1 to Jan 2.", "addendum.md", "1")

        assertEquals(listOf(period, exception), RuleSet.from(listOf(processed("pto.md", period, exception))).active)

        val replaced = RuleSet.from(listOf(processed("pto.md", period, exception), processed("addendum.md", newer)))
        assertEquals(listOf(newer), replaced.active)
        assertEquals(listOf(period, exception), replaced.replaced)
    }

    @Test
    fun `changes compare the clauses of a topic`() {
        val period = Rule("blackout", Scope("US"), "Nov 15 to Jan 5.", "pto.md", "5.1")
        val exception = Rule("blackout", Scope("US"), "Up to 3 days.", "pto.md", "5.2")
        val newException = exception.copy(text = "Up to 2 days.")
        val extra = Rule("blackout", Scope("US"), "Sick use is not affected.", "pto.md", "5.4")

        val changes = PolicyChanges.between(listOf(period, exception), listOf(period, newException, extra))

        assertEquals(listOf(RuleChange(exception, newException)), changes.changed)
        assertEquals(listOf(extra), changes.added)
        assertEquals(emptyList(), changes.removed)
        assertEquals(listOf(exception), PolicyChanges.between(listOf(period, exception), listOf(period)).removed)
    }

    private fun processed(name: String, vararg rules: Rule) = file(name).processed(rules.toList())
}
