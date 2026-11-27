package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.domain.policy.Section
import java.io.InputStream
import java.net.URI
import java.util.UUID

/** Original policy files, kept private per company. */
interface FileStorage {
    fun put(companyId: String, fileId: UUID, upload: Upload)

    fun read(companyId: String, fileId: UUID): ByteArray

    /** A short-lived URL that downloads the original file under [fileName]. */
    fun downloadUrl(companyId: String, fileId: UUID, fileName: String): URI

    fun delete(companyId: String, fileIds: Collection<UUID>)
}

/**
 * Intermediate processing results (extracted sections, rules) for a file, so that document text
 * travels between workflow steps by key and never through workflow history.
 */
interface ProcessingStorage {
    /** Stores [content] under [name] for the file and returns its key. */
    fun putResult(companyId: String, fileId: UUID, name: String, content: ByteArray): String

    fun getResult(key: String): ByteArray

    fun deleteResults(companyId: String, fileId: UUID)
}

/** Reads the plain text of a PDF, DOCX or TXT file. */
fun interface TextExtractor {
    fun extract(fileName: String, content: ByteArray): String
}

/** Extracts policy rules from document sections with a language model. */
fun interface RuleExtractor {
    fun extract(sections: List<Section>): List<ExtractedRule>
}

class Upload(val name: String, val contentType: String?, val sizeBytes: Long, val content: () -> InputStream)

/** Hands an uploaded file over to asynchronous processing (Temporal workers). */
fun interface PolicyFileProcessing {
    fun start(companyId: String, fileId: UUID)
}

data class DirectoryGroup(val email: String, val name: String, val memberCount: Int)

/** The customer's directory (Google Workspace). */
interface DirectoryGroups {
    fun search(companyId: String, query: String?): List<DirectoryGroup>

    fun members(companyId: String, groupEmail: String): Set<Member>
}
