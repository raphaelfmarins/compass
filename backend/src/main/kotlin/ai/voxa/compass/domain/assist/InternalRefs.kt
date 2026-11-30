package ai.voxa.compass.domain.assist

/**
 * Internal ids must never reach the manager: the answer prompt numbers its rules R1, R2, ... ([Candidate.ref]), and
 * policy documents name each other by internal document ids (POL-12, DOC-7, SOP-3), optionally with a section
 * (POL-03 §3.2). [strip] removes them, with the words that only introduce them ("under R2", "(see POL-12)"), and tidies
 * the punctuation left behind. Sections alone (§3.2, Cl. 12), amounts (R$ 100) and other codes (CID-10, NR-7, form
 * HR-12) are kept; the reply's sources already say which policy applies.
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

    private const val RULE_REF = """\bR\d{1,3}\b"""
    private const val DOCUMENT_ID = """\b(?:POL|DOC|SOP)-\d{1,4}\b(?:\s*§\s*\d+(?:\.\d+)*)?"""
    private const val REF = """(?:$RULE_REF|$DOCUMENT_ID)"""
    private const val REFS = """$REF(?:\s*(?:,|;|/|&|-|–|and|or|e|ou|et)\s*$REF)*"""
    private const val LEAD = """(?i:\b(?:see|per|under|according to|cf\.|selon|d'après|voir|conforme|segundo|ver|veja)\s+)?""" +
        """(?i:\b(?:the|a|o|la|le)\s+)?(?i:\b(?:rules?|regras?|règles?)\s+)?"""
    private val ANY = Regex(REF)
    private val BRACKETED = Regex("""[ \t]*[(\[]\s*$LEAD$REFS\s*[)\]]""")
    private val BARE = Regex("$LEAD$REFS")
    private val EMPTY_BRACKETS = Regex("""[ \t]*\(\s*\)""")
}
