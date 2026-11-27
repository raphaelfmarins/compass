package ai.voxa.compass.controller

import ai.voxa.compass.service.PolicyAdminService
import ai.voxa.compass.service.Upload
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.util.UUID

@RestController
@RequestMapping("/api/admin/policy")
class PolicyAdminController(private val service: PolicyAdminService) {
    @GetMapping
    fun overview(@CompanyId companyId: String) = service.policy(companyId).toOverviewDto()

    @GetMapping("/versions/{versionId}/topics")
    fun topics(@CompanyId companyId: String, @PathVariable versionId: UUID, @RequestParam country: Country) =
        service.version(companyId, versionId).rulesIn(country.name)
            .groupingBy { it.topic }.eachCount()
            .map { (name, count) -> TopicDto(name, count) }

    @GetMapping("/versions/{versionId}/rules")
    fun rules(
        @CompanyId companyId: String,
        @PathVariable versionId: UUID,
        @RequestParam country: Country,
        @RequestParam(required = false) topic: String?,
        @RequestParam(required = false) fileId: UUID?,
    ): List<RuleDto> {
        val version = service.version(companyId, versionId)
        return version.rulesIn(country.name)
            .map { version.toDto(it, withReplaced = true) }
            .filter { (topic == null || it.topic == topic) && (fileId == null || it.source.fileId == fileId) }
    }

    @GetMapping("/versions/{versionId}/changes")
    fun changes(
        @CompanyId companyId: String,
        @PathVariable versionId: UUID,
        @RequestParam country: Country,
        @RequestParam(required = false) type: ChangeType?,
    ) = service.changes(companyId, versionId, country.name).toDto(type)

    @GetMapping("/versions/{versionId}/files")
    fun files(@CompanyId companyId: String, @PathVariable versionId: UUID) =
        service.version(companyId, versionId).files.map { it.toDto() }

    @PostMapping("/versions/{versionId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun restore(@CompanyId companyId: String, @PathVariable versionId: UUID, @RequestBody request: RolloutRequest) =
        service.restore(companyId, versionId, request.toMap())

    @GetMapping("/files/{fileId}/download")
    fun download(@CompanyId companyId: String, @PathVariable fileId: UUID): ResponseEntity<Void> =
        ResponseEntity.status(HttpStatus.FOUND).location(service.downloadUrl(companyId, fileId)).build()

    @DeleteMapping("/draft")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun discardDraft(@CompanyId companyId: String) = service.discardDraft(companyId)

    @PostMapping("/draft/files")
    @ResponseStatus(HttpStatus.CREATED)
    fun upload(@CompanyId companyId: String, @RequestPart("files") files: List<MultipartFile>) =
        service.upload(companyId, files.map { it.toUpload() }).map { it.toDto() }

    @PutMapping("/draft/files/{fileId}")
    fun replace(@CompanyId companyId: String, @PathVariable fileId: UUID, @RequestPart("file") file: MultipartFile) =
        service.replace(companyId, fileId, file.toUpload()).toDto()

    @DeleteMapping("/draft/files/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun remove(@CompanyId companyId: String, @PathVariable fileId: UUID) = service.remove(companyId, fileId)

    @PostMapping("/draft/publish")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun publish(@CompanyId companyId: String, @UserName userName: String?, @RequestBody request: RolloutRequest) =
        service.publish(companyId, request.toMap(), userName)

    private fun MultipartFile.toUpload() = Upload(originalFilename.orEmpty(), contentType, size) { inputStream }
}
