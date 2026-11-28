package ai.voxa.compass.repository

import ai.voxa.compass.config.StorageProperties
import ai.voxa.compass.service.FileStorage
import ai.voxa.compass.service.ProcessingStorage
import ai.voxa.compass.service.Upload
import org.springframework.stereotype.Component
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.ObjectIdentifier
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

@Component
class S3FileStorage(
    private val s3: S3Client,
    private val presigner: S3Presigner,
    private val properties: StorageProperties,
) : FileStorage, ProcessingStorage {
    override fun put(companyId: String, fileId: UUID, upload: Upload) {
        upload.content().use { content ->
            s3.putObject(
                {
                    it.bucket(properties.bucket)
                        .key(key(companyId, fileId))
                        .contentType(upload.contentType ?: DEFAULT_CONTENT_TYPE)
                        .contentLength(upload.sizeBytes)
                },
                RequestBody.fromInputStream(content, upload.sizeBytes),
            )
        }
    }

    override fun read(companyId: String, fileId: UUID): ByteArray = get(key(companyId, fileId))

    override fun downloadUrl(companyId: String, fileId: UUID, fileName: String): URI {
        val encodedName = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20")
        val request = presigner.presignGetObject { presign ->
            presign.signatureDuration(properties.downloadUrlTtl).getObjectRequest {
                it.bucket(properties.bucket)
                    .key(key(companyId, fileId))
                    .responseContentDisposition("attachment; filename*=UTF-8''$encodedName")
            }
        }
        return request.url().toURI()
    }

    override fun delete(companyId: String, fileIds: Collection<UUID>) {
        if (fileIds.isEmpty()) return
        s3.deleteObjects { request ->
            request.bucket(properties.bucket).delete { delete ->
                delete.objects(fileIds.map { ObjectIdentifier.builder().key(key(companyId, it)).build() })
            }
        }
    }

    override fun purge(companyId: String, fileId: UUID) {
        val key = key(companyId, fileId)
        val versions = s3.listObjectVersionsPaginator { it.bucket(properties.bucket).prefix(key) }
        val identifiers = (versions.versions().filter { it.key() == key }.map { it.versionId() } +
            versions.deleteMarkers().filter { it.key() == key }.map { it.versionId() })
            .map { ObjectIdentifier.builder().key(key).versionId(it).build() }
        if (identifiers.isEmpty()) return
        identifiers.chunked(MAX_DELETE_BATCH).forEach { batch ->
            s3.deleteObjects { request -> request.bucket(properties.bucket).delete { it.objects(batch) } }
        }
    }

    override fun putResult(companyId: String, fileId: UUID, name: String, content: ByteArray): String {
        val key = resultsPrefix(companyId, fileId) + name
        s3.putObject({ it.bucket(properties.bucket).key(key).contentType(JSON_CONTENT_TYPE) }, RequestBody.fromBytes(content))
        return key
    }

    override fun getResult(key: String): ByteArray = get(key)

    override fun deleteResults(companyId: String, fileId: UUID) {
        val keys = s3.listObjectsV2Paginator { it.bucket(properties.bucket).prefix(resultsPrefix(companyId, fileId)) }
            .contents()
            .map { ObjectIdentifier.builder().key(it.key()).build() }
        if (keys.isEmpty()) return
        s3.deleteObjects { request -> request.bucket(properties.bucket).delete { it.objects(keys) } }
    }

    private fun get(key: String): ByteArray =
        s3.getObjectAsBytes { it.bucket(properties.bucket).key(key) }.asByteArray()

    private fun resultsPrefix(companyId: String, fileId: UUID) = "$companyId/processing/$fileId/"

    companion object {
        private const val DEFAULT_CONTENT_TYPE = "application/octet-stream"
        private const val JSON_CONTENT_TYPE = "application/json"
        private const val MAX_DELETE_BATCH = 1000

        /** The object key of an original policy file. */
        fun key(companyId: String, fileId: UUID) = "$companyId/policy-files/$fileId"
    }
}
