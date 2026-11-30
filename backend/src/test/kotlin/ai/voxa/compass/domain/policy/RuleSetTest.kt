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

    @Test
    fun `the key is topic, subject and contract type, ignoring the subject's case and spacing`() {
        val older = Rule("Vacation  accrual", brazil, "30 days", "a.pdf", topic = RuleTopic.TIME_OFF)
        val newer = Rule("vacation accrual", brazil, "20 days", "b.pdf", topic = RuleTopic.TIME_OFF)
        val otherSubject = Rule("vacation notice", brazil, "30 days ahead", "b.pdf", topic = RuleTopic.TIME_OFF)
        val otherTopic = Rule("vacation accrual", brazil, "Ask HR", "b.pdf", topic = RuleTopic.OTHER)

        val rules = RuleSet.from(listOf(processed("a.pdf", older), processed("b.pdf", newer, otherSubject, otherTopic)))

        assertEquals(listOf(newer, otherSubject, otherTopic), rules.active)
        assertEquals(older, rules.replacedBy(newer))
    }

    @Test
    fun `a country file replaces a global rule only in its country`() {
        val global = Rule("notice", Scope(listOf("BR", "FR", "US")), "30 days ahead.", "global.pdf", "1.1")
        val brazil = Rule("notice", Scope("BR"), "45 days ahead.", "brasil.pdf", "2")

        val rules = RuleSet.from(listOf(processed("global.pdf", global), processed("brasil.pdf", brazil)))

        assertEquals(listOf(global.inCountries(listOf("FR", "US")), brazil), rules.active)
        assertEquals(listOf(global.inCountries(listOf("BR"))), rules.replaced)
        assertEquals(global.id, rules.replacedBy(brazil)?.id)
        assertEquals(null, rules.replacedBy(rules.active.first()))
    }

    @Test
    fun `a newer global rule replaces the older rule of every country`() {
        val brazil = Rule("notice", Scope("BR"), "45 days ahead.", "brasil.pdf", "2")
        val global = Rule("notice", Scope(listOf("BR", "FR")), "30 days ahead.", "global.pdf", "1.1")

        val rules = RuleSet.from(listOf(processed("brasil.pdf", brazil), processed("global.pdf", global)))

        assertEquals(listOf(global), rules.active)
        assertEquals(listOf(brazil), rules.replaced)
    }

    @Test
    fun `version rules fill only the countries the files leave uncovered`() {
        val file = Rule("contact", Scope("BR"), "From the file", "a.pdf")
        val kept = Rule("contact", Scope(listOf("BR", "FR")), "Kept", "old.pdf", origin = RuleOrigin.PREVIOUS_VERSION)

        val rules = RuleSet.from(listOf(processed("a.pdf", file)), listOf(kept))

        assertEquals(listOf(file, kept.inCountries(listOf("FR"))), rules.active)
    }

    private fun processed(name: String, vararg rules: Rule) = file(name).processed(rules.toList())
}
