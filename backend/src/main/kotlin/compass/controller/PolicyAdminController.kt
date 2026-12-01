package compass.controller

import compass.domain.access.Language
import compass.domain.policy.RuleTopic
import compass.service.PolicyAdminService
import compass.service.RuleTranslationService
import compass.service.Upload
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
class PolicyAdminController(private val service: PolicyAdminService, private val translations: RuleTranslationService) {
    @GetMapping
    fun overview(@CompanyId companyId: String) = service.policy(companyId).toOverviewDto()
    /** Every topic, in order, with its rule count; without a country, of every country, each rule counted once. */
    @GetMapping("/versions/{versionId}/topics")
    fun topics(@CompanyId companyId: String, @PathVariable versionId: UUID, @RequestParam(required = false) country: Country?): List<TopicDto> {
        val counts = service.version(companyId, versionId).sharedRulesIn(country?.name).groupingBy { it.rule.topic }.eachCount()
        return RuleTopic.entries.map { TopicDto(it, counts[it] ?: 0) }
    }

    /** Without a country, the rules of every country, each once; with a language, their stored translations. */
    @GetMapping("/versions/{versionId}/rules")
    fun rules(
        @CompanyId companyId: String,
        @PathVariable versionId: UUID,
        @RequestParam(required = false) country: Country?,
        @RequestParam(required = false) topic: RuleTopic?,
        @RequestParam(required = false) fileId: UUID?,
        @RequestParam(required = false) language: String?,
    ): List<RuleDto> {
        val version = service.version(companyId, versionId)
        val rules = version.sharedRulesIn(country?.name)
            .filter { topic == null || it.rule.topic == topic }
            .filter { fileId == null || version.toDto(it.rule, it.countries).source?.fileId == fileId }
            .map { it to version.replacedBy(it) }
        val translations = language?.let(Language::fromTag)
            ?.let { translations.stored(rules.flatMap { (rule, replaced) -> listOfNotNull(rule.rule, replaced) }, it) }
            .orEmpty()
        return rules.map { (rule, replaced) -> version.toDto(rule.rule, rule.countries, replaced, translations) }
    }

    /** Changes against live; without a country, of every country, each change once; with a language, their stored translations. */
    @GetMapping("/versions/{versionId}/changes")
    fun changes(
        @CompanyId companyId: String,
        @PathVariable versionId: UUID,
        @RequestParam(required = false) country: Country?,
        @RequestParam(required = false) type: ChangeType?,
        @RequestParam(required = false) language: String?,
    ): ChangeListDto {
        val into = language?.let(Language::fromTag)
        return service.changes(companyId, versionId, Country.entries.map { it.name })
            .toDto(country?.name, type) { rules -> into?.let { translations.stored(rules, it) }.orEmpty() }
    }

    @GetMapping("/versions/{versionId}/files")
    fun files(@CompanyId companyId: String, @PathVariable versionId: UUID) =
        service.version(companyId, versionId).files.map { it.toDto() }

    /**
     * Replaces the draft the Admin saw ([replacing], absent when there was none) with a copy of a previous version and
     * returns it; it goes live when published.
     */
    @PostMapping("/versions/{versionId}/restore")
    @ResponseStatus(HttpStatus.CREATED)
    fun restore(@CompanyId companyId: String, @PathVariable versionId: UUID, @RequestParam(required = false) replacing: UUID?) =
        service.restore(companyId, versionId, replacing).run { toVersionDto(checkNotNull(draft)) }

    @GetMapping("/files/{fileId}/download")
    fun download(@CompanyId companyId: String, @PathVariable fileId: UUID): ResponseEntity<Void> =
        ResponseEntity.status(HttpStatus.FOUND).location(service.downloadUrl(companyId, fileId)).build()

    @DeleteMapping("/draft")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun discardDraft(@CompanyId companyId: String) = service.discardDraft(companyId)

    @PostMapping("/draft/files")
    fun upload(@CompanyId companyId: String, @RequestPart("files") files: List<MultipartFile>) =
        service.upload(companyId, files.map { it.toUpload() }).toDto()

    @PutMapping("/draft/files/{fileId}")
    fun replace(@CompanyId companyId: String, @PathVariable fileId: UUID, @RequestPart("file") file: MultipartFile) =
        service.replace(companyId, fileId, file.toUpload()).toDto()

    @DeleteMapping("/draft/files/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun remove(@CompanyId companyId: String, @PathVariable fileId: UUID) = service.remove(companyId, fileId)

    /** Starts publishing and returns at once; the overview shows the progress until the draft is live. */
    @PostMapping("/draft/publish")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun publish(@CompanyId companyId: String, @UserName userName: String?, @RequestBody request: PublishRequest) =
        service.publish(companyId, request.toMap(), userName, request.gapFix?.toDomain()).toPublishStateDto()

    private fun MultipartFile.toUpload() = Upload(originalFilename.orEmpty(), contentType, size) { inputStream }
}
