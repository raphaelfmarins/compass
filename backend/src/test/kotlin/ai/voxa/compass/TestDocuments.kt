package ai.voxa.compass

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic documents built in memory for tests. */
object TestDocuments {
    /** A PDF with one line of text per page. */
    fun pdf(vararg pages: String): ByteArray = ByteArrayOutputStream().also { out ->
        PDDocument().use { document ->
            pages.forEach { text ->
                val page = PDPage().also(document::addPage)
                PDPageContentStream(document, page).use { content ->
                    content.beginText()
                    content.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                    content.newLineAtOffset(72f, 700f)
                    content.showText(text)
                    content.endText()
                }
            }
            document.save(out)
        }
    }.toByteArray()

    /** A minimal WordprocessingML package with one paragraph per entry, plus any [extraParts] (name to content). */
    fun docx(vararg paragraphs: String, contentType: String = DOCX_MAIN, extraParts: Map<String, ByteArray> = emptyMap()): ByteArray {
        val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        val parts = mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/word/document.xml" ContentType="$contentType"/>
                </Types>""".trimIndent().toByteArray(),
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>""".trimIndent().toByteArray(),
            "word/document.xml" to """<?xml version="1.0" encoding="UTF-8"?>
                <w:document xmlns:w="$w"><w:body>${paragraphs.joinToString("") { "<w:p><w:r><w:t>$it</w:t></w:r></w:p>" }}</w:body></w:document>"""
                .trimIndent().toByteArray(),
        ) + extraParts
        return zip(parts)
    }

    fun zip(parts: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            parts.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    const val DOCX_MAIN = "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"
    const val DOCM_MAIN = "application/vnd.ms-word.document.macroEnabled.main+xml"
}
