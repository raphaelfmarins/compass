package ai.voxa.compass.domain.access

enum class Language(val tag: String) {
    EN_US("en-US"),
    PT_BR("pt-BR"),
    FR_FR("fr-FR"),
    ;

    companion object {
        fun fromTag(tag: String): Language =
            requireNotNull(entries.firstOrNull { it.tag == tag }) { "Unsupported language $tag" }
    }
}
