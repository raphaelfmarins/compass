package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SharedRuleTest {
    private fun rule(country: String, text: String, topic: String = "vacation", file: String = "global.txt", contract: String? = null) =
        Rule(topic, Scope(country, contract), text, file, "1.1")

    @Test
    fun `copies of a global rule are one rule for every country they cover`() {
        val brazil = rule("BR", "Ask 30 days ahead.")
        val france = rule("FR", "Ask 30 days ahead.")
        val us = rule("US", "Ask 30 days ahead.")
        val local = rule("BR", "30 days of vacation.", file = "brasil.txt")

        val shared = SharedRule.of(listOf(us, brazil, local, france))

        assertEquals(listOf(listOf(us, brazil, france), listOf(local)), shared.map { it.copies })
        assertEquals(listOf(listOf("BR", "FR", "US"), listOf("BR")), shared.map { it.countries })
        assertEquals(us, shared.first().rule)
    }

    @Test
    fun `rules differing in text, topic, file, section or contract type stay apart`() {
        val base = rule("BR", "Ask 30 days ahead.")
        val others = listOf(
            rule("FR", "Ask 31 days ahead."),
            rule("FR", "Ask 30 days ahead.", topic = "leave"),
            rule("FR", "Ask 30 days ahead.", file = "other.txt"),
            rule("FR", "Ask 30 days ahead.", contract = "CDI"),
            rule("FR", "Ask 30 days ahead.").copy(section = "1.2"),
        )

        assertEquals(6, SharedRule.of(listOf(base) + others).size)
    }

    @Test
    fun `a rule applies in its countries, and in all of them when no country is asked`() {
        val shared = SharedRule.of(listOf(rule("BR", "x"), rule("FR", "x"))).single()

        assertEquals(listOf(true, true, false, true), listOf("BR", "FR", "US", null).map(shared::appliesIn))
    }
}
