package ai.voxa.compass.domain.policy

/** Cleans extracted document text before any model reads it, and finds its links. */
object TextScreening {
    private const val MAX_LINKS = 200
    private val URL = Regex("""(?i)\bhttps?://[^\s<>"'()\[\]{}]+""")
    private val TRAILING_PUNCTUATION = ".,;:!?".toSet()

    /**
     * Removes characters that hide text from a reader but not from a model: zero-width characters,
     * bidirectional controls and Unicode tag characters (U+E0000 to U+E007F).
     */
    fun stripHiddenCharacters(text: String): String {
        val out = StringBuilder(text.length)
        text.codePoints().forEach { if (!isHidden(it)) out.appendCodePoint(it) }
        return out.toString()
    }

    /** Distinct http(s) links in order of appearance, without trailing punctuation. */
    fun links(text: String): List<String> = URL.findAll(text)
        .map { it.value.trimEnd { c -> c in TRAILING_PUNCTUATION } }
        .distinct()
        .take(MAX_LINKS)
        .toList()

    /** The host of a link, lower case, or null when it has none. */
    fun host(link: String): String? = runCatching { java.net.URI(link).host }.getOrNull()
        ?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() }

    private fun isHidden(codePoint: Int): Boolean =
        codePoint in 0x200B..0x200F || // zero-width space, non-joiner, joiner; LRM, RLM
            codePoint in 0x202A..0x202E || // bidi embeddings and overrides
            codePoint in 0x2060..0x2064 || // word joiner, invisible operators
            codePoint in 0x2066..0x2069 || // bidi isolates
            codePoint == 0x061C || // Arabic letter mark
            codePoint == 0x180E || // Mongolian vowel separator
            codePoint == 0xFEFF || // zero-width no-break space
            codePoint in 0xE0000..0xE007F // tag characters
}
