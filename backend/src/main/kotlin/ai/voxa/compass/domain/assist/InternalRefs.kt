package ai.voxa.compass.domain.assist

/**
 * The answer prompt numbers its rules R1, R2, ... ([Candidate.ref]); those refs are internal and must never reach the
 * manager. [strip] removes them, with the words that only introduce them ("under R2", "(see R1, R4)"), and tidies the
 * punctuation left behind. Policy citations (§3.2, Cl. 12, POL-03) and amounts (R$ 100) are not refs.
 */
object InternalRefs {
    fun strip(text: String): String {
        if (!ANY.containsMatchIn(text)) return text
        val stripped = text
            .replace(BRACKETED, "")
            .replace(BARE, "")
            .replace(EMPTY_BRACKETS, "")
            .replace(Regex("\\(\\s*[,;]\\s*"), "(")
            .replace(Regex("\\s*[,;]\\s*\\)"), ")")
            .replace(Regex("([,;:])(?:\\s*[,;:])+"), "$1")
            .replace(Regex("[ \\t]+([.,;:!?)])"), "$1")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("^[\\s,;:]+"), "")
            .trim()
        return if (text.firstOrNull()?.isUpperCase() == true) stripped.replaceFirstChar { it.uppercaseChar() } else stripped
    }

    private const val REF = """\bR\d{1,3}\b"""
    private const val REFS = """$REF(?:\s*(?:,|;|/|&|-|–|and|or|e|ou|et)\s*$REF)*"""
    private const val LEAD = """(?i:\b(?:see|per|under|according to|cf\.|selon|d'après|voir|conforme|segundo|ver|veja)\s+)?""" +
        """(?i:\b(?:the|a|o|la|le)\s+)?(?i:\b(?:rules?|regras?|règles?)\s+)?"""
    private val ANY = Regex(REF)
    private val BRACKETED = Regex("""[ \t]*[(\[]\s*$LEAD$REFS\s*[)\]]""")
    private val BARE = Regex("$LEAD$REFS")
    private val EMPTY_BRACKETS = Regex("""[ \t]*\(\s*\)""")
}
