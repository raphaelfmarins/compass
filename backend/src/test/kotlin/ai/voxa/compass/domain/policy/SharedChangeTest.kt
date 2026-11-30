package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SharedChangeTest {
    private fun rule(country: String, text: String, topic: String = "vacation", file: String = "global.txt") =
        Rule(topic, Scope(country), text, file)

    @Test
    fun `a change made in several countries is one change for those countries, grouped by kind`() {
        val before = { country: String -> rule(country, "30 days") }
        val after = { country: String -> rule(country, "20 days") }
        val keptBr = rule("BR", "Kept", topic = "parking").copy(origin = RuleOrigin.PREVIOUS_VERSION)
        val addedFr = rule("FR", "Remote work 2 days", topic = "remote work", file = "france.txt")
        val byCountry = mapOf(
            "BR" to PolicyChanges(emptyList(), listOf(RuleChange(before("BR"), after("BR"))), emptyList(), listOf(keptBr)),
            "FR" to PolicyChanges(listOf(addedFr), listOf(RuleChange(before("FR"), after("FR"))), emptyList()),
            "US" to PolicyChanges(emptyList(), listOf(RuleChange(before("US"), after("US"))), emptyList()),
        )

        val shared = SharedChange.of(byCountry)

        assertEquals(
            listOf(
                Triple(SharedChange.Kind.ADDED, addedFr.text, listOf("FR")),
                Triple(SharedChange.Kind.CHANGED, "20 days", listOf("BR", "FR", "US")),
                Triple(SharedChange.Kind.KEPT, "Kept", listOf("BR")),
            ),
            shared.map { Triple(it.kind, it.after?.text, it.countries) },
        )
        assertEquals("30 days", shared[1].before?.text)
    }

    @Test
    fun `the same new text replacing different old texts are different changes`() {
        val byCountry = mapOf(
            "BR" to PolicyChanges(emptyList(), listOf(RuleChange(rule("BR", "30 days"), rule("BR", "20 days"))), emptyList()),
            "FR" to PolicyChanges(emptyList(), listOf(RuleChange(rule("FR", "25 days"), rule("FR", "20 days"))), emptyList()),
        )

        assertEquals(2, SharedChange.of(byCountry).size)
    }

    @Test
    fun `removed rules merge across countries too`() {
        val byCountry = listOf("BR", "US").associateWith { PolicyChanges(emptyList(), emptyList(), listOf(rule(it, "Free parking"))) }

        val removed = SharedChange.of(byCountry).single()

        assertEquals(SharedChange.Kind.REMOVED, removed.kind)
        assertEquals(listOf("BR", "US"), removed.countries)
        assertEquals(null, removed.after)
    }
}
