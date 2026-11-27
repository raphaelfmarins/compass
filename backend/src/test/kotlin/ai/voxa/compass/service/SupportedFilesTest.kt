package ai.voxa.compass.service

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

class SupportedFilesTest {
    @Test
    fun `pdf, docx and txt files are accepted in any case`() {
        assertEquals("a.pdf", SupportedFiles.requireSupported("a.pdf"))
        assertEquals("b.DOCX", SupportedFiles.requireSupported("b.DOCX"))
        assertEquals("c.txt", SupportedFiles.requireSupported("c.txt"))
    }

    @Test
    fun `client paths are stripped from the name`() {
        assertEquals("handbook.pdf", SupportedFiles.requireSupported("C:\\Users\\hr\\handbook.pdf"))
        assertEquals("handbook.pdf", SupportedFiles.requireSupported("/tmp/handbook.pdf"))
    }

    @Test
    fun `other formats are unsupported`() {
        assertThrows<UnsupportedFileTypeException> { SupportedFiles.requireSupported("photo.png") }
        assertThrows<UnsupportedFileTypeException> { SupportedFiles.requireSupported("README") }
    }

    @Test
    fun `a name is required`() {
        assertThrows<IllegalArgumentException> { SupportedFiles.requireSupported(" ") }
    }
}
