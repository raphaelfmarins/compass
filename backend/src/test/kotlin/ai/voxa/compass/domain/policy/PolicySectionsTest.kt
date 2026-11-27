package ai.voxa.compass.domain.policy

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PolicySectionsTest {
    @Test
    fun `splits markdown headings into titled sections`() {
        val text = """
            # US — Paid Time Off

            Intro paragraph.

            ## 1. Scope

            1.1 Applies to hourly staff.

            ## 2. Accrual

            2.1 One hour per 20 hours worked.
        """.trimIndent()

        val sections = PolicySections.split(text)

        assertEquals(listOf("US — Paid Time Off", "1. Scope", "2. Accrual"), sections.map { it.title })
        assertEquals("Intro paragraph.", sections[0].text)
        assertEquals("2.1 One hour per 20 hours worked.", sections[2].text)
    }

    @Test
    fun `recognises numbered headings from PDF and DOCX text`() {
        val text = """
            Leaves of Absence
            1. Scope
            Applies to hourly staff in Texas.
            2. Jury duty
            Paid for up to three days.
        """.trimIndent()

        val sections = PolicySections.split(text)

        assertEquals(listOf(null, "1. Scope", "2. Jury duty"), sections.map { it.title })
        assertEquals("Leaves of Absence", sections[0].text)
    }

    @Test
    fun `numbered clauses with long text are not headings`() {
        val text = "1. Scope\n1.1 This policy applies to hourly employees in Varanda stores in Texas, currently Austin."

        val sections = PolicySections.split(text)

        assertEquals(1, sections.size)
        assertTrue(sections[0].text.startsWith("1.1 This policy"))
    }

    @Test
    fun `drops headings without content and blank text`() {
        assertEquals(emptyList(), PolicySections.split("  \n\n "))
        assertEquals(listOf("2. Rules"), PolicySections.split("# 1. Empty\n## 2. Rules\nText").map { it.title })
    }

    @Test
    fun `groups sections into chunks that respect the size limit`() {
        val sections = listOf(
            Section("A", "a".repeat(40)),
            Section("B", "b".repeat(40)),
            Section("C", "c".repeat(40)),
        )

        val chunks = PolicySections.chunks(sections, maxChars = 100)

        assertEquals(listOf(listOf("A", "B"), listOf("C")), chunks.map { chunk -> chunk.map { it.title } })
    }

    @Test
    fun `splits an oversized section by paragraphs, keeping its title`() {
        val paragraph = "p".repeat(60)
        val sections = listOf(Section("Long", "$paragraph\n\n$paragraph\n\n$paragraph"))

        val chunks = PolicySections.chunks(sections, maxChars = 130)

        assertEquals(2, chunks.size)
        assertTrue(chunks.flatten().all { it.title == "Long" && it.text.length <= 130 })
        assertEquals(3, chunks.flatten().sumOf { it.text.split("\n\n").size })
    }

    @Test
    fun `cuts a single paragraph longer than the limit`() {
        val chunks = PolicySections.chunks(listOf(Section(null, "x".repeat(250))), maxChars = 100)

        assertEquals(listOf(100, 100, 50), chunks.flatten().map { it.text.length })
    }

    @Test
    fun `rejects a non positive limit`() {
        assertThrows<IllegalArgumentException> { PolicySections.chunks(emptyList(), maxChars = 0) }
    }
}
