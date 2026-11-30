package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PolicyChangesTest {
    private val brazil = Scope("BR")

    @Test
    fun `detects added, changed and removed rules`() {
        val unchanged = Rule("dress code", brazil, "casual", "a.pdf")
        val vacationBefore = Rule("vacation", brazil, "30 days", "a.pdf")
        val vacationAfter = Rule("vacation", brazil, "20 days", "b.pdf")
        val removed = Rule("parking", brazil, "free", "a.pdf")
        val added = Rule("remote work", brazil, "2 days a week", "b.pdf")

        val changes = PolicyChanges.between(
            live = listOf(unchanged, vacationBefore, removed),
            draft = listOf(unchanged, vacationAfter, added),
        )

        assertEquals(listOf(added), changes.added)
        assertEquals(listOf(RuleChange(vacationBefore, vacationAfter)), changes.changed)
        assertEquals(listOf(removed), changes.removed)
    }

    @Test
    fun `same text from another file is not a change`() {
        val before = Rule("vacation", brazil, "30 days", "a.pdf")
        val after = Rule("vacation", brazil, "30 days", "b.pdf")

        val changes = PolicyChanges.between(live = listOf(before), draft = listOf(after))

        assertEquals(PolicyChanges(emptyList(), emptyList(), emptyList()), changes)
    }

    @Test
    fun `the same subject under another topic is a removal and an addition`() {
        val before = Rule("notice", brazil, "30 days", "a.pdf", topic = RuleTopic.TIME_OFF)
        val after = Rule("notice", brazil, "20 days", "a.pdf", topic = RuleTopic.SEPARATION)

        val changes = PolicyChanges.between(live = listOf(before), draft = listOf(after))

        assertEquals(PolicyChanges(listOf(after), emptyList(), listOf(before)), changes)
    }

    @Test
    fun `a clause whose subject differs only in case and spacing is a change, not a removal`() {
        val before = Rule("Vacation  Notice", brazil, "30 days", "a.pdf", "3.1", topic = RuleTopic.TIME_OFF)
        val after = Rule("vacation notice", brazil, "45 days", "a.pdf", "3.1", topic = RuleTopic.TIME_OFF)

        assertEquals(listOf(RuleChange(before, after)), PolicyChanges.between(listOf(before), listOf(after)).changed)
    }
}
