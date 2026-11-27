package ai.voxa.compass.domain.policy

/** A titled part of a policy document; text before the first heading has no title. */
data class Section(val title: String?, val text: String)

/** Splits extracted document text into sections and groups them into chunks small enough for one model call. */
object PolicySections {
    private val MARKDOWN_HEADING = Regex("""^#{1,6}\s+(.+)$""")
    private val NUMBERED_HEADING = Regex("""^\d+\.\s+\S.*$""")
    private const val MAX_NUMBERED_HEADING_LENGTH = 60
    private const val PARAGRAPH_BREAK = "\n\n"

    fun split(text: String): List<Section> {
        val sections = mutableListOf<Section>()
        var title: String? = null
        val body = mutableListOf<String>()

        fun flush() {
            val content = normalize(body)
            if (content.isNotEmpty()) sections += Section(title, content)
            body.clear()
        }

        text.lines().map { it.trimEnd() }.forEach { line ->
            val heading = headingOf(line.trim())
            if (heading != null) {
                flush()
                title = heading
            } else {
                body += line
            }
        }
        flush()
        return sections
    }

    /** Groups sections in order into chunks of at most [maxChars] characters of text. */
    fun chunks(sections: List<Section>, maxChars: Int): List<List<Section>> {
        require(maxChars > 0) { "maxChars must be positive" }
        val chunks = mutableListOf<List<Section>>()
        var current = mutableListOf<Section>()
        var size = 0
        sections.flatMap { pieces(it, maxChars) }.forEach { piece ->
            if (current.isNotEmpty() && size + piece.text.length > maxChars) {
                chunks += current
                current = mutableListOf()
                size = 0
            }
            current += piece
            size += piece.text.length
        }
        if (current.isNotEmpty()) chunks += current
        return chunks
    }

    private fun headingOf(line: String): String? {
        MARKDOWN_HEADING.matchEntire(line)?.let { return it.groupValues[1].trim() }
        val numbered = NUMBERED_HEADING.matches(line) &&
            line.length <= MAX_NUMBERED_HEADING_LENGTH &&
            !line.endsWith('.') &&
            !line.endsWith(':')
        return line.takeIf { numbered }
    }

    private fun normalize(lines: List<String>): String = lines
        .joinToString("\n")
        .trim()
        .replace(Regex("""\n{3,}"""), PARAGRAPH_BREAK)

    /** Splits a section longer than [maxChars] by paragraphs, cutting paragraphs that alone exceed it. */
    private fun pieces(section: Section, maxChars: Int): List<Section> {
        if (section.text.length <= maxChars) return listOf(section)
        val paragraphs = section.text.split(PARAGRAPH_BREAK).flatMap { it.chunked(maxChars) }
        val pieces = mutableListOf<String>()
        var current = ""
        paragraphs.forEach { paragraph ->
            current = when {
                current.isEmpty() -> paragraph
                current.length + PARAGRAPH_BREAK.length + paragraph.length <= maxChars -> current + PARAGRAPH_BREAK + paragraph
                else -> {
                    pieces += current
                    paragraph
                }
            }
        }
        if (current.isNotEmpty()) pieces += current
        return pieces.map { Section(section.title, it) }
    }
}
