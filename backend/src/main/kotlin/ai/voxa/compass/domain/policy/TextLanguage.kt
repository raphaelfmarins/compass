package ai.voxa.compass.domain.policy

import ai.voxa.compass.domain.access.Language

/** Tells the language of a policy text (en, pt, fr) from its most common words, so quotes can say "Portuguese original". */
object TextLanguage {
    private val WORDS = mapOf(
        "en" to setOf("the", "and", "of", "to", "is", "are", "be", "for", "with", "must", "may", "days", "employee"),
        "pt" to setOf("o", "os", "as", "de", "do", "da", "dos", "das", "e", "é", "não", "com", "para", "dias", "empregado", "férias", "um", "uma"),
        "fr" to setOf("le", "la", "les", "de", "des", "du", "et", "est", "pour", "avec", "jours", "salarié", "congés", "un", "une", "au", "aux"),
    )
    private const val MIN_HITS = 2

    /** The language tag, or null when the text is too short or unclear. */
    fun detect(text: String): String? {
        val scores = scores(text)
        val best = scores.maxBy { it.value }
        val tied = scores.count { it.value == best.value } > 1
        return best.key.takeIf { best.value >= MIN_HITS && !tied }
    }

    /** How many of each language's common words (en, pt, fr) [text] has. */
    fun scores(text: String): Map<String, Int> {
        val words = text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return WORDS.mapValues { (_, common) -> words.count { it in common } }
    }

    /** The language tag of [text] when it is clearly written in a language other than [language], else null. */
    fun foreignTo(text: String, language: Language): String? =
        detect(text)?.takeIf { it != language.tag.substringBefore('-') }
}
