package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language

/**
 * Internal ids must never reach the manager: the answer prompt numbers its rules R1, R2, ... ([Candidate.ref]), and
 * policy documents name each other by internal document ids (POL-12, DOC-7, SOP-3), optionally with a section
 * (POL-03 §3.2). [strip] removes rule refs and the citations of document ids (in brackets or after a lead-in such as
 * "see"), with the words that only introduce them, and tidies the punctuation left behind. A document id that is part
 * of the sentence ("Follow POL-12") becomes "the policy" in the answer language: Compass does not know which document
 * an id names, and the reply's sources already say which policies apply. Sections alone (§3.2, Cl. 12), amounts
 * (R$ 100) and other codes (CID-10, NR-7, form HR-12) are kept.
 */
object InternalRefs {
    fun strip(text: String, language: Language): String {
        if (!ANY.containsMatchIn(text)) return text
        val stripped = text
            .replace(BRACKETED, "")
            .replace(LED, "")
            .replace(BARE_RULES, "")
            .let { it.replace(BARE_DOCUMENTS) { match -> policy(language, startsSentence = SENTENCE_START.containsMatchIn(it.substring(0, match.range.first))) } }
            .replace(EMPTY_BRACKETS, "")
            .replace(Regex("\\(\\s*[,;]\\s*"), "(")
            .replace(Regex("\\s*[,;]\\s*\\)"), ")")
            .replace(Regex("([,;:])(?:\\s*[,;:])+"), "$1")
            .replace(Regex("[ \\t]+([.,;:!?)])"), "$1")
            .replace(Regex("[,;:]([.!?])"), "$1")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("^[\\s,;:]+"), "")
            .trim()
        return if (text.firstOrNull()?.isUpperCase() == true) stripped.replaceFirstChar { it.uppercaseChar() } else stripped
    }

    private const val RULE_REF = """\bR\d{1,3}\b"""
    private const val DOCUMENT_ID = """\b(?:POL|DOC|SOP)-\d{1,4}\b(?:\s*§\s*\d+(?:\.\d+)*)?"""
    private const val JOIN = """\s*(?:,|;|/|&|-|–|and|or|e|ou|et)\s*"""
    private const val REF = """(?:$RULE_REF|$DOCUMENT_ID)"""
    private const val REFS = """$REF(?:$JOIN$REF)*"""
    private const val RULE_REFS = """$RULE_REF(?:$JOIN$RULE_REF)*"""
    private const val DOCUMENT_IDS = """$DOCUMENT_ID(?:$JOIN$DOCUMENT_ID)*"""
    private const val LEAD_WORD = """(?i:\b(?:see|per|under|according to|cf\.|selon|d'après|voir|conforme|segundo|ver|veja)\s+)"""
    private const val ARTICLE = """(?i:\b(?:the|a|o|la|le)\s+)?"""
    private const val NOUN = """(?i:\b(?:rules?|regras?|règles?)\s+)?"""
    private val ANY = Regex(REF)
    private val BRACKETED = Regex("""[ \t]*[(\[]\s*$LEAD_WORD?$ARTICLE$NOUN$REFS\s*[)\]]""")
    private val LED = Regex("$LEAD_WORD$ARTICLE$NOUN$REFS")
    private val BARE_RULES = Regex("$ARTICLE$NOUN$RULE_REFS")
    private val BARE_DOCUMENTS = Regex("$ARTICLE$DOCUMENT_IDS")
    private val EMPTY_BRACKETS = Regex("""[ \t]*\(\s*\)""")

    /** Text before a match that ends a sentence (or is empty), so the match starts one. */
    private val SENTENCE_START = Regex("""(?:^|[.!?])\s*$""")

    private fun policy(language: Language, startsSentence: Boolean): String =
        POLICY.getValue(language).let { if (startsSentence) it.replaceFirstChar(Char::uppercaseChar) else it }

    private val POLICY = mapOf(
        Language.EN_US to "the policy",
        Language.PT_BR to "a política",
        Language.FR_FR to "la politique",
    )
}
