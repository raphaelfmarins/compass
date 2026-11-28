package ai.voxa.compass.domain.policy

import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/** Why an upload is not accepted. Rejected files are never stored. */
enum class RejectionReason { UNSUPPORTED_TYPE, TOO_LARGE, PASSWORD_PROTECTED, MACROS, EMBEDDED_CONTENT, ZIP_BOMB }

/**
 * Checks an upload before it is stored: the real type by magic bytes (PDF, DOCX or TXT), size, password
 * protection, macros, embedded executables or OLE objects, and zip bombs. Byte-level checks only; the malware
 * scan during processing covers what they cannot see (e.g. objects inside compressed PDF streams).
 */
object FileInspection {
    const val MAX_SIZE_BYTES = 50L * 1024 * 1024

    /** Expanded DOCX content above this size, or a high compression ratio, is treated as a zip bomb. */
    private const val MAX_EXPANDED_BYTES = 200L * 1024 * 1024
    private const val MAX_RATIO = 100
    private const val MIN_BYTES_FOR_RATIO = 10L * 1024 * 1024
    private const val MAX_ENTRIES = 10_000
    private const val TEXT_SAMPLE_BYTES = 8192

    private val PDF_MAGIC = "%PDF-".toByteArray()
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val OLE_MAGIC = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
    private val MACRO_EXTENSIONS = setOf("docm", "dotm")
    private val EXECUTABLE_EXTENSIONS = setOf("exe", "dll", "bat", "cmd", "com", "scr", "msi", "js", "vbs", "ps1", "jar", "sh")

    /** The file name without any client path; blank names are invalid. */
    fun fileName(originalName: String): String {
        val name = originalName.substringAfterLast('/').substringAfterLast('\\').trim()
        require(name.isNotEmpty()) { "File name is required" }
        return name
    }

    /** Returns why the file is rejected, or null when it is accepted. [content] holds at most [MAX_SIZE_BYTES] + 1 bytes. */
    fun inspect(name: String, sizeBytes: Long, content: ByteArray): RejectionReason? {
        val extension = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        if (extension in MACRO_EXTENSIONS) return RejectionReason.MACROS
        if (sizeBytes > MAX_SIZE_BYTES || content.size > MAX_SIZE_BYTES) return RejectionReason.TOO_LARGE
        return when (extension) {
            "pdf" -> inspectPdf(content)
            "docx" -> inspectDocx(content)
            "txt" -> inspectText(content)
            else -> RejectionReason.UNSUPPORTED_TYPE
        }
    }

    private fun inspectPdf(content: ByteArray): RejectionReason? {
        if (indexOf(content, PDF_MAGIC, limit = 1024) < 0) return RejectionReason.UNSUPPORTED_TYPE
        return when {
            contains(content, "/Encrypt") -> RejectionReason.PASSWORD_PROTECTED
            contains(content, "/EmbeddedFile") || contains(content, "/Launch") -> RejectionReason.EMBEDDED_CONTENT
            else -> null
        }
    }

    private fun inspectDocx(content: ByteArray): RejectionReason? {
        // Password-protected Office files are an encrypted package inside an OLE container, not a zip.
        if (startsWith(content, OLE_MAGIC)) return RejectionReason.PASSWORD_PROTECTED
        if (!startsWith(content, ZIP_MAGIC)) return RejectionReason.UNSUPPORTED_TYPE
        return try {
            inspectZip(content)
        } catch (e: IOException) {
            RejectionReason.UNSUPPORTED_TYPE
        } catch (e: IllegalArgumentException) {
            RejectionReason.UNSUPPORTED_TYPE
        }
    }

    private fun inspectZip(content: ByteArray): RejectionReason? {
        var entries = 0
        var expanded = 0L
        var hasDocument = false
        val buffer = ByteArray(64 * 1024)
        ZipInputStream(ByteArrayInputStream(content)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) return RejectionReason.ZIP_BOMB
                val path = entry.name.lowercase()
                entryFinding(path)?.let { return it }
                if (path == "word/document.xml") hasDocument = true
                val isContentTypes = path == "[content_types].xml"
                val types = StringBuilder()
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    expanded += read
                    if (expanded > MAX_EXPANDED_BYTES) return RejectionReason.ZIP_BOMB
                    if (isContentTypes) types.append(String(buffer, 0, read, Charsets.UTF_8))
                }
                if (isContentTypes && types.contains("macroEnabled", ignoreCase = true)) return RejectionReason.MACROS
            }
        }
        if (expanded > MIN_BYTES_FOR_RATIO && expanded / content.size.coerceAtLeast(1) > MAX_RATIO) return RejectionReason.ZIP_BOMB
        return if (hasDocument) null else RejectionReason.UNSUPPORTED_TYPE
    }

    private fun entryFinding(path: String): RejectionReason? {
        val fileName = path.substringAfterLast('/')
        val extension = fileName.substringAfterLast('.', missingDelimiterValue = "")
        return when {
            fileName.startsWith("vbaproject") || fileName == "vbadata.xml" -> RejectionReason.MACROS
            "/embeddings/" in "/$path" || "/activex/" in "/$path" || fileName.startsWith("oleobject") -> RejectionReason.EMBEDDED_CONTENT
            extension in EXECUTABLE_EXTENSIONS -> RejectionReason.EMBEDDED_CONTENT
            else -> null
        }
    }

    /** Plain text has no NUL bytes and is not a known binary format renamed to .txt. */
    private fun inspectText(content: ByteArray): RejectionReason? {
        val isBinary = startsWith(content, PDF_MAGIC) || startsWith(content, ZIP_MAGIC) || startsWith(content, OLE_MAGIC) ||
            content.asSequence().take(TEXT_SAMPLE_BYTES).any { it == 0.toByte() }
        return if (isBinary) RejectionReason.UNSUPPORTED_TYPE else null
    }

    private fun startsWith(content: ByteArray, prefix: ByteArray) =
        content.size >= prefix.size && prefix.indices.all { content[it] == prefix[it] }

    private fun contains(content: ByteArray, token: String) = indexOf(content, token.toByteArray()) >= 0

    private fun indexOf(content: ByteArray, token: ByteArray, limit: Int = content.size): Int {
        val last = minOf(limit, content.size - token.size)
        outer@ for (start in 0..last) {
            for (i in token.indices) if (content[start + i] != token[i]) continue@outer
            return start
        }
        return -1
    }
}
