package ai.voxa.compass.repository

import ai.voxa.compass.Fixtures
import ai.voxa.compass.service.UnprocessableFileException
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertTrue

class TikaTextExtractorTest {
    private val extractor = TikaTextExtractor()

    @Test
    fun `reads plain text keeping accents`() {
        val text = extractor.extract("ferias.txt", Fixtures.policy("03-brasil-ferias-e-folgas.md").toByteArray())

        assertTrue(text.contains("Férias"))
    }

    @Test
    fun `reads DOCX paragraphs`() {
        val docx = docx("2. Accrual", "Hourly full-time employees accrue 1 hour of PTO for every 20 hours worked.")

        val text = extractor.extract("pto.docx", docx)

        assertTrue(text.contains("2. Accrual"))
        assertTrue(text.contains("1 hour of PTO for every 20 hours worked"))
    }

    @Test
    fun `reads PDF text`() {
        val pdf = ByteArrayOutputStream().also { out ->
            PDDocument().use { document ->
                val page = PDPage().also(document::addPage)
                PDPageContentStream(document, page).use { content ->
                    content.beginText()
                    content.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                    content.newLineAtOffset(72f, 700f)
                    content.showText("Up to 40 hours of unused PTO carry over.")
                    content.endText()
                }
                document.save(out)
            }
        }.toByteArray()

        assertTrue(extractor.extract("pto.pdf", pdf).contains("Up to 40 hours of unused PTO carry over."))
    }

    @Test
    fun `a corrupt file is unprocessable`() {
        assertThrows<UnprocessableFileException> {
            extractor.extract("broken.pdf", "%PDF-1.7\nnot really a pdf".toByteArray())
        }
    }

    /** A minimal WordprocessingML package with one paragraph per line. */
    private fun docx(vararg paragraphs: String): ByteArray {
        val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        val parts = mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>""",
            "word/document.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                <w:document xmlns:w="$w"><w:body>${paragraphs.joinToString("") { "<w:p><w:r><w:t>$it</w:t></w:r></w:p>" }}</w:body></w:document>""",
        )
        return ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                parts.forEach { (name, xml) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(xml.trimIndent().toByteArray())
                    zip.closeEntry()
                }
            }
        }.toByteArray()
    }
}
