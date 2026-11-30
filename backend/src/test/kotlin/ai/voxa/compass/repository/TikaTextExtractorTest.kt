package ai.voxa.compass.repository

import ai.voxa.compass.Fixtures
import ai.voxa.compass.TestDocuments
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.service.UnprocessableFileException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TikaTextExtractorTest {
    private val extractor = TikaTextExtractor()

    @Test
    fun `reads plain text keeping accents, as one unpaged page`() {
        val text = extractor.extract("ferias.txt", Fixtures.policy("03-brasil-ferias-e-folgas.md").toByteArray())

        assertFalse(text.paged)
        assertEquals(1, text.pages.size)
        assertTrue(text.text.contains("Férias"))
    }

    @Test
    fun `reads DOCX paragraphs`() {
        val docx = TestDocuments.docx("2. Accrual", "Hourly full-time employees accrue 1 hour of PTO for every 20 hours worked.")

        val text = extractor.extract("pto.docx", docx)

        assertFalse(text.paged)
        assertTrue(text.text.contains("2. Accrual"))
        assertTrue(text.text.contains("1 hour of PTO for every 20 hours worked"))
    }

    @Test
    fun `reads PDF text page by page`() {
        val pdf = TestDocuments.pdf("Up to 40 hours of unused PTO carry over.", "Payout happens at separation.")

        val text = extractor.extract("pto.pdf", pdf)

        assertTrue(text.paged)
        assertEquals(2, text.pages.size)
        assertTrue(text.pages[0].contains("Up to 40 hours of unused PTO carry over."))
        assertTrue(text.pages[1].contains("Payout happens at separation."))
    }

    @Test
    fun `a corrupt file is unprocessable`() {
        val error = assertThrows<UnprocessableFileException> {
            extractor.extract("broken.pdf", "%PDF-1.7\nnot really a pdf".toByteArray())
        }

        assertEquals(FailureReason.UNREADABLE, error.reason)
    }
}
