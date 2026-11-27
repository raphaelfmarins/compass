package ai.voxa.compass.repository

import ai.voxa.compass.config.StorageProperties
import ai.voxa.compass.service.FileStorage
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
) : FileStorage {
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

    private fun key(companyId: String, fileId: UUID) = "$companyId/policy-files/$fileId"

    private companion object {
        const val DEFAULT_CONTENT_TYPE = "application/octet-stream"
    }
}
