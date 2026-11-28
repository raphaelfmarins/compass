package ai.voxa.compass.domain.policy

import ai.voxa.compass.TestDocuments
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileInspectionTest {
    private fun inspect(name: String, content: ByteArray, size: Long = content.size.toLong()) =
        FileInspection.inspect(name, size, content)

    private val pdf = TestDocuments.pdf("Vacation is 30 days.")
    private val docx = TestDocuments.docx("Vacation is 30 days.")

    @Test
    fun `accepts real PDF, DOCX and TXT files`() {
        assertNull(inspect("handbook.pdf", pdf))
        assertNull(inspect("handbook.DOCX", docx))
        assertNull(inspect("handbook.txt", "Férias: 30 dias.".toByteArray()))
    }

    @Test
    fun `strips client paths from file names and requires a name`() {
        assertEquals("handbook.pdf", FileInspection.fileName("C:\\Users\\hr\\handbook.pdf"))
        assertEquals("handbook.pdf", FileInspection.fileName("/tmp/handbook.pdf "))
        assertThrows<IllegalArgumentException> { FileInspection.fileName(" / ") }
    }

    @Test
    fun `other extensions are unsupported`() {
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("handbook.doc", docx))
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("handbook", docx))
    }

    @Test
    fun `the real type must match the extension`() {
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("handbook.pdf", docx))
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("handbook.docx", pdf))
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("handbook.txt", pdf))
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("handbook.txt", docx))
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("binary.txt", byteArrayOf(0x41, 0x00, 0x42)))
    }

    @Test
    fun `a zip that is not a Word document is unsupported`() {
        val zip = TestDocuments.zip(mapOf("notes.txt" to "hello".toByteArray()))

        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("notes.docx", zip))
    }

    @Test
    fun `a corrupt zip is unsupported`() {
        assertEquals(RejectionReason.UNSUPPORTED_TYPE, inspect("broken.docx", docx.copyOf(40)))
    }

    @Test
    fun `files above 50 MB are too large`() {
        assertEquals(RejectionReason.TOO_LARGE, inspect("handbook.pdf", pdf, size = FileInspection.MAX_SIZE_BYTES + 1))
    }

    @Test
    fun `password protected files are rejected`() {
        val encryptedPdf = "%PDF-1.7\n1 0 obj\n<< /Filter /Standard >>\ntrailer\n<< /Encrypt 1 0 R >>\n%%EOF".toByteArray()
        val encryptedDocx = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(), 0, 0)

        assertEquals(RejectionReason.PASSWORD_PROTECTED, inspect("handbook.pdf", encryptedPdf))
        assertEquals(RejectionReason.PASSWORD_PROTECTED, inspect("handbook.docx", encryptedDocx))
    }

    @Test
    fun `documents with macros are rejected`() {
        val withVba = TestDocuments.docx("Text", extraParts = mapOf("word/vbaProject.bin" to byteArrayOf(1, 2, 3)))
        val macroEnabled = TestDocuments.docx("Text", contentType = TestDocuments.DOCM_MAIN)

        assertEquals(RejectionReason.MACROS, inspect("benefits-2026.docm", docx))
        assertEquals(RejectionReason.MACROS, inspect("benefits.docx", withVba))
        assertEquals(RejectionReason.MACROS, inspect("benefits.docx", macroEnabled))
    }

    @Test
    fun `embedded executables and OLE objects are rejected`() {
        val ole = TestDocuments.docx("Text", extraParts = mapOf("word/embeddings/oleObject1.bin" to byteArrayOf(1)))
        val activeX = TestDocuments.docx("Text", extraParts = mapOf("word/activeX/activeX1.xml" to byteArrayOf(1)))
        val exe = TestDocuments.docx("Text", extraParts = mapOf("word/media/setup.exe" to byteArrayOf(1)))
        val pdfAttachment = "%PDF-1.7\n1 0 obj\n<< /Type /EmbeddedFile >>\nendobj\n%%EOF".toByteArray()
        val pdfLaunch = "%PDF-1.7\n1 0 obj\n<< /S /Launch /F (cmd.exe) >>\nendobj\n%%EOF".toByteArray()

        listOf(ole, activeX, exe).forEach { assertEquals(RejectionReason.EMBEDDED_CONTENT, inspect("handbook.docx", it)) }
        assertEquals(RejectionReason.EMBEDDED_CONTENT, inspect("handbook.pdf", pdfAttachment))
        assertEquals(RejectionReason.EMBEDDED_CONTENT, inspect("handbook.pdf", pdfLaunch))
    }

    @Test
    fun `highly compressed content is a zip bomb`() {
        val bomb = TestDocuments.docx("Text", extraParts = mapOf("word/padding.xml" to ByteArray(20 * 1024 * 1024)))

        assertEquals(RejectionReason.ZIP_BOMB, inspect("handbook.docx", bomb))
    }

    @Test
    fun `too many entries is a zip bomb`() {
        val parts = (1..10_001).associate { "word/part$it.xml" to byteArrayOf(1) }
        val many = TestDocuments.docx("Text", extraParts = parts)

        assertEquals(RejectionReason.ZIP_BOMB, inspect("handbook.docx", many))
    }
}
