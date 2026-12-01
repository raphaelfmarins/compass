package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Customer
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.domain.policy.Section
import java.io.InputStream
import java.net.URI
import java.time.Instant
import java.util.UUID

/** Original policy files, kept private per company. */
interface FileStorage {
    fun put(companyId: String, fileId: UUID, upload: Upload)

    fun read(companyId: String, fileId: UUID): ByteArray

    /** A short-lived URL that downloads the original file under [fileName]. */
    fun downloadUrl(companyId: String, fileId: UUID, fileName: String): URI

    fun delete(companyId: String, fileIds: Collection<UUID>)

    /** Deletes the original with every stored version of it (the bucket is versioned), e.g. when it carries malware. */
    fun purge(companyId: String, fileId: UUID)
}

enum class ScanStatus { PENDING, CLEAN, THREATS_FOUND, UNSCANNABLE }

/** The malware scan of an uploaded original (GuardDuty Malware Protection for S3 in AWS). */
fun interface MalwareScan {
    fun status(companyId: String, fileId: UUID): ScanStatus
}

/** Detects prompt-injection attempts hidden in document text (Bedrock Guardrails prompt-attack filter in AWS). */
fun interface InjectionDetector {
    fun containsInjection(text: String): Boolean
}

/** Checks the reputation of links found in documents; returns the ones that must not be recommended. */
fun interface LinkReputation {
    fun unsafe(links: List<String>): Set<String>
}

enum class FindingKind { REJECTED, MALWARE, HIDDEN_INSTRUCTIONS, UNSAFE_LINKS }

/** An audit record of a file security finding; never carries file content (no text, no links). */
data class SecurityFinding(
    val companyId: String,
    val fileId: UUID?,
    val fileName: String,
    val kind: FindingKind,
    val reason: String? = null,
    val page: Int? = null,
    val linkCount: Int? = null,
)

fun interface SecurityFindings {
    fun record(finding: SecurityFinding)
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

/** Document text by page; [paged] is false when the format has no pages (DOCX, TXT) and [pages] holds one entry. */
data class ExtractedText(val pages: List<String>, val paged: Boolean) {
    val text: String get() = pages.joinToString("\n\n")
}

/** Reads the plain text of a PDF, DOCX or TXT file. */
fun interface TextExtractor {
    fun extract(fileName: String, content: ByteArray): ExtractedText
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

/** Hands a requested publish over to the durable publish workflow (Temporal workers); starting twice is harmless. */
fun interface PolicyPublishing {
    fun start(companyId: String, versionId: UUID)
}

data class DirectoryGroup(val email: String, val name: String, val memberCount: Int)

/**
 * Each company's directory: Google Workspace, or the configured demo groups. Fails with
 * [DirectoryUnavailableException] when the directory cannot be read.
 */
interface DirectoryGroups {
    fun search(companyId: String, query: String?): List<DirectoryGroup>

    fun members(companyId: String, groupEmail: String): Set<Member>

    /** Whether [email] belongs to the group, also through nested groups. */
    fun isMember(companyId: String, groupEmail: String, email: String): Boolean
}

/** The customers' configuration (`config/customers`). */
interface Customers {
    fun find(companyId: String): Customer?

    fun all(): List<Customer>
}

/** A customer's directory secret (service-account key and admin subject, JSON); never logged. */
fun interface DirectoryCredentials {
    fun secret(secretName: String): String
}

/** Directory admins and when each person was last checked against the directory. */
interface DirectoryRoleStore {
    fun checkedAt(companyId: String, email: String): Instant?

    fun isAdmin(companyId: String, email: String): Boolean

    /** Stores one person's admin role as just read from the directory. */
    fun saveCheck(companyId: String, email: String, admin: Boolean, at: Instant)

    /** The company's admins as the access sync read them. */
    fun replaceAdmins(companyId: String, emails: Set<String>)
}
