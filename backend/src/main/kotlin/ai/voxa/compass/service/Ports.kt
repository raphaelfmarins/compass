package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Member
import java.io.InputStream
import java.net.URI
import java.util.UUID

/** Original policy files, kept private per company. */
interface FileStorage {
    fun put(companyId: String, fileId: UUID, upload: Upload)

    /** A short-lived URL that downloads the original file under [fileName]. */
    fun downloadUrl(companyId: String, fileId: UUID, fileName: String): URI

    fun delete(companyId: String, fileIds: Collection<UUID>)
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
