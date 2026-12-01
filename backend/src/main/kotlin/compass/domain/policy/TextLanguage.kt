package compass.domain.policy

import compass.domain.access.Language

/** Tells the language of a policy text (en, pt, fr) from its most common words, so quotes can say "Portuguese original". */
object TextLanguage {
    private val WORDS = mapOf(
        "en" to setOf("the", "and", "of", "to", "is", "are", "be", "for", "with", "must", "may", "days", "employee"),
        "pt" to setOf("o", "os", "as", "de", "do", "da", "dos", "das", "e", "é", "não", "com", "para", "dias", "empregado", "férias", "um", "uma"),
        "fr" to setOf("le", "la", "les", "de", "des", "du", "et", "est", "pour", "avec", "jours", "salarié", "congés", "un", "une", "au", "aux"),
    )
    private const val MIN_HITS = 2

    /** The language tag, or null when the text is too short or unclear. */
    fun detect(text: String): String? = leading(text, MIN_HITS)

    /**
     * The language tag of the most common words in [text], even a single one, so a short or mixed-language rule
     * ("Dispensa sem justa causa requires notice") still gets one; null when it has none or languages tie.
     */
    fun likely(text: String): String? = leading(text, 1)

    /** How many of each language's common words (en, pt, fr) [text] has. */
    fun scores(text: String): Map<String, Int> {
        val words = text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return WORDS.mapValues { (_, common) -> words.count { it in common } }
    }

    /** The [likely] language tag of [text] when it is other than [language], else null. */
    fun foreignTo(text: String, language: Language): String? =
        likely(text)?.takeIf { it != language.tag.substringBefore('-') }

    private fun leading(text: String, minHits: Int): String? {
        val scores = scores(text)
        val best = scores.maxBy { it.value }
        val tied = scores.count { it.value == best.value } > 1
        return best.key.takeIf { best.value >= minHits && !tied }
    }
}
