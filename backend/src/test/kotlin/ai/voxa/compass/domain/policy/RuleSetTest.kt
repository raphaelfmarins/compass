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

    private fun processed(name: String, vararg rules: Rule) = file(name).processed(rules.toList())
}
