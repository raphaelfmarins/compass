package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.policy.PolicySections
import ai.voxa.compass.domain.policy.Section

/** One part of a source document: a heading or a numbered clause (3.2) and its text. */
data class SourcePart(val title: String?, val text: String, val cited: Boolean = false)

/**
 * A policy document as managers read it from a source chip: its sections, with numbered clauses on their own so the
 * cited one can be marked.
 */
object SourceView {
    private val CLAUSE = Regex("""^(\d+(?:\.\d+)+)\s+(.*)""", RegexOption.DOT_MATCHES_ALL)

    fun parts(text: String, citedSection: String?): List<SourcePart> {
        val parts = PolicySections.split(text).flatMap(::split)
        val cited = citedSection?.removePrefix("§")?.trim()?.takeIf { it.isNotEmpty() } ?: return parts
        val index = parts.indexOfFirst { it.title == cited }.takeIf { it >= 0 }
            ?: parts.indexOfFirst { title -> title.title?.let { it.startsWith("$cited.") || it.startsWith("$cited ") } == true }
        return parts.mapIndexed { i, part -> if (i == index) part.copy(cited = true) else part }
    }

    private fun split(section: Section): List<SourcePart> {
        val parts = mutableListOf(SourcePart(section.title, ""))
        section.text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { paragraph ->
            val clause = CLAUSE.matchEntire(paragraph)
            if (clause != null) {
                parts += SourcePart(clause.groupValues[1], clause.groupValues[2].trim())
            } else {
                val last = parts.removeAt(parts.lastIndex)
                parts += last.copy(text = listOf(last.text, paragraph).filter { it.isNotEmpty() }.joinToString("\n\n"))
            }
        }
        return parts.filter { it.title != null || it.text.isNotEmpty() }
    }
}
