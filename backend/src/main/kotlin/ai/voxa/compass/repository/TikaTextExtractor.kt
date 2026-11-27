package ai.voxa.compass.repository

import ai.voxa.compass.service.TextExtractor
import ai.voxa.compass.service.UnprocessableFileException
import org.apache.tika.Tika
import org.apache.tika.exception.TikaException
import org.apache.tika.metadata.Metadata
import org.apache.tika.metadata.TikaCoreProperties
import org.springframework.stereotype.Component
import java.io.ByteArrayInputStream

/** Apache Tika text extraction for PDF, DOCX and TXT. */
@Component
class TikaTextExtractor : TextExtractor {
    private val tika = Tika().apply { maxStringLength = MAX_TEXT_LENGTH }

    override fun extract(fileName: String, content: ByteArray): String {
        val metadata = Metadata().apply { set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName) }
        return try {
            tika.parseToString(ByteArrayInputStream(content), metadata)
        } catch (e: TikaException) {
            throw UnprocessableFileException("Could not read text from this file", e)
        }
    }

    private companion object {
        const val MAX_TEXT_LENGTH = 10_000_000
    }
}
