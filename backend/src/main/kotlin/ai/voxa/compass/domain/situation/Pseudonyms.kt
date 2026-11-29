package ai.voxa.compass.domain.situation

/**
 * Replaces names and contact details with stable placeholders ([[P1]], [[C1]]) before a conversation is stored, and
 * restores them for the owning manager. [entries] maps each placeholder to the original value; it is stored apart
 * from the conversation.
 */
class Pseudonyms(entries: Map<String, String> = emptyMap()) {
    val entries: Map<String, String> = LinkedHashMap(entries)

    /** Adds [names] (as the manager wrote them) and the emails and phone numbers found in [text]. */
    fun with(names: Collection<String>, text: String = ""): Pseudonyms {
        val next = LinkedHashMap(entries)
        fun add(value: String, prefix: String) {
            if (value in next.values) return
            val number = next.keys.count { it.startsWith("[[$prefix") } + 1
            next["[[$prefix$number]]"] = value
        }
        names.map { it.trim() }.filter(::isUsableName).forEach { add(it, PERSON) }
        contacts(text).forEach { add(it, CONTACT) }
        return Pseudonyms(next)
    }

    /** Replaces every known value, longest first, matching whole words only. */
    fun hide(text: String): String = entries.entries
        .sortedByDescending { it.value.length }
        .fold(text) { result, (placeholder, value) -> wholeWord(value).replace(result, Regex.escapeReplacement(placeholder)) }

    fun reveal(text: String): String = entries.entries.fold(text) { result, (placeholder, value) -> result.replace(placeholder, value) }

    private fun isUsableName(name: String) =
        name.length >= MIN_NAME_LENGTH && name.none { it in UNSAFE_CHARACTERS } && !name.startsWith("[[")

    private fun wholeWord(value: String) = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(value)}(?![\\p{L}\\p{N}])")

    private companion object {
        const val PERSON = "P"
        const val CONTACT = "C"
        const val MIN_NAME_LENGTH = 2
        const val MIN_PHONE_DIGITS = 9
        val UNSAFE_CHARACTERS = "\"\\[]{}<>".toSet()
        val EMAIL = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")
        val PHONE = Regex("\\+?\\d[\\d ().-]{7,}\\d")

        fun contacts(text: String): List<String> =
            EMAIL.findAll(text).map { it.value }.toList() +
                PHONE.findAll(text).map { it.value }.filter { phone -> phone.count(Char::isDigit) >= MIN_PHONE_DIGITS }
    }
}
