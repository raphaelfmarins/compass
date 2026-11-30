package ai.voxa.compass.repository

import ai.voxa.compass.service.ExtractedText
import ai.voxa.compass.service.TextExtractor
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.service.UnprocessableFileException
import org.apache.tika.exception.TikaException
import org.apache.tika.exception.WriteLimitReachedException
import org.apache.tika.io.TikaInputStream
import org.apache.tika.metadata.Metadata
import org.apache.tika.metadata.TikaCoreProperties
import org.apache.tika.parser.AutoDetectParser
import org.apache.tika.parser.ParseContext
import org.apache.tika.sax.BodyContentHandler
import org.apache.tika.sax.ToTextContentHandler
import org.apache.tika.sax.WriteOutContentHandler
import org.springframework.stereotype.Component
import org.xml.sax.Attributes
import org.xml.sax.SAXException
import java.io.StringWriter
import java.io.Writer

/** Apache Tika text extraction for PDF, DOCX and TXT; PDF text keeps its pages. */
@Component
class TikaTextExtractor : TextExtractor {
    private val parser = AutoDetectParser()

    override fun extract(fileName: String, content: ByteArray): ExtractedText {
        val metadata = Metadata().apply { set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName) }
        val writer = StringWriter()
        val pages = PageMarkingHandler(writer)
        try {
            TikaInputStream.get(content).use { stream ->
                parser.parse(stream, BodyContentHandler(WriteOutContentHandler(pages, MAX_TEXT_LENGTH)), metadata, ParseContext())
            }
        } catch (e: TikaException) {
            throw UnprocessableFileException(FailureReason.UNREADABLE, e)
        } catch (e: SAXException) {
            // Very long documents keep their first MAX_TEXT_LENGTH characters.
            if (!WriteLimitReachedException.isWriteLimitReached(e)) throw UnprocessableFileException(FailureReason.UNREADABLE, e)
        }
        val text = writer.toString()
        if (!pages.paged) return ExtractedText(listOf(text), paged = false)
        return ExtractedText(text.split(PAGE_BREAK).drop(1), paged = true)
    }

    /** Writes a page break where Tika starts a page (`<div class="page">`, emitted for PDF). */
    private class PageMarkingHandler(private val writer: Writer) : ToTextContentHandler(writer) {
        var paged = false
            private set

        override fun startElement(uri: String?, localName: String?, qName: String?, atts: Attributes?) {
            if (localName == "div" && atts?.getValue("class") == "page") {
                paged = true
                writer.write(PAGE_BREAK.toInt())
            }
            super.startElement(uri, localName, qName, atts)
        }
    }

    private companion object {
        const val MAX_TEXT_LENGTH = 10_000_000
        const val PAGE_BREAK = '\u000C'
    }
}
