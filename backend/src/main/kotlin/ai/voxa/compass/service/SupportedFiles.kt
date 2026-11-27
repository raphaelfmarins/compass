package ai.voxa.compass.service

/** Policy files Admins can upload: PDF, DOCX and plain text. */
object SupportedFiles {
    private val EXTENSIONS = setOf("pdf", "docx", "txt")

    /** Returns the file name without any client path, or fails when the format is not supported. */
    fun requireSupported(originalName: String): String {
        val name = originalName.substringAfterLast('/').substringAfterLast('\\').trim()
        require(name.isNotEmpty()) { "File name is required" }
        val extension = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        if (extension !in EXTENSIONS) throw UnsupportedFileTypeException("Only PDF, DOCX and TXT files are supported")
        return name
    }
}
