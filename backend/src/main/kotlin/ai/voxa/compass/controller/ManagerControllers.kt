package ai.voxa.compass.controller

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Role
import ai.voxa.compass.domain.situation.AssistantMessage
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationList
import ai.voxa.compass.service.AssistStep
import ai.voxa.compass.service.Caller
import ai.voxa.compass.service.ManagerService
import ai.voxa.compass.service.PreviewService
import ai.voxa.compass.service.SituationService
import ai.voxa.compass.service.SourceService
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.Clock
import java.util.UUID

@RestController
@RequestMapping("/api/me")
class MeController(private val managers: ManagerService) {
    @GetMapping
    fun me(@CompanyId companyId: String, @UserEmail email: String) = managers.me(companyId, email).toDto()

    /** The roles the security filter computed for this request from the company's directory. */
    @GetMapping("/roles")
    fun roles(authentication: Authentication) = RolesDto(
        Role.entries.filter { role -> authentication.authorities.any { it.authority == "ROLE_${role.name}" } },
    )

    @PutMapping("/preferences")
    fun preferences(@CompanyId companyId: String, @UserEmail email: String, @RequestBody request: PreferencesRequest) =
        managers.updatePreferences(companyId, email, language(request.language), HomeLocation(request.location)).toDto()
}

/** A manager's situations; replies come as JSON, or as server-sent events when the client accepts them. */
@RestController
@RequestMapping("/api/situations")
class SituationController(private val situations: SituationService, private val stream: ReplyStream) {
    @GetMapping
    fun list(
        @CompanyId companyId: String,
        @UserEmail email: String,
        @RequestParam(required = false) route: Route?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "${SituationList.PAGE_SIZE}") limit: Int,
    ) = situations.list(Caller(companyId, email), route, cursor, limit).toDto()

    @GetMapping("/search")
    fun search(@CompanyId companyId: String, @UserEmail email: String, @RequestParam(required = false) q: String?) =
        situations.search(Caller(companyId, email), q?.take(MAX_QUERY)).map { it.toDto() }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@CompanyId companyId: String, @UserEmail email: String, @RequestBody request: NewMessageRequest) =
        situations.create(Caller(companyId, email), request.checked()).toDto()

    @PostMapping(produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun createStreamed(@CompanyId companyId: String, @UserEmail email: String, @RequestBody request: NewMessageRequest): SseEmitter {
        val text = request.checked()
        return stream.stream { progress, send ->
            situations.create(Caller(companyId, email), text, progress)
                .also { send("situation", mapOf("id" to it.id)) }
                .let { it.messages.last() as AssistantMessage }
                .toDto()
        }
    }

    @GetMapping("/{situationId}")
    fun get(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID) =
        situations.get(Caller(companyId, email), situationId).toDto()

    @PatchMapping("/{situationId}")
    fun update(
        @CompanyId companyId: String,
        @UserEmail email: String,
        @PathVariable situationId: UUID,
        @RequestBody request: UpdateSituationRequest,
    ) = situations.update(Caller(companyId, email), situationId, request.title, request.pinned).toDto()

    @DeleteMapping("/{situationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID) =
        situations.delete(Caller(companyId, email), situationId)

    @PostMapping("/{situationId}/done")
    fun done(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID, @RequestBody request: DoneRequest) =
        situations.markDone(Caller(companyId, email), situationId, request.outcome).toDto()

    @PostMapping("/{situationId}/reopen")
    fun reopen(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID) =
        situations.reopen(Caller(companyId, email), situationId).toDto()

    @PostMapping("/{situationId}/messages")
    fun post(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID, @RequestBody request: NewMessageRequest) =
        situations.post(Caller(companyId, email), situationId, request.checked()).toDto()

    @PostMapping("/{situationId}/messages", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun postStreamed(
        @CompanyId companyId: String,
        @UserEmail email: String,
        @PathVariable situationId: UUID,
        @RequestBody request: NewMessageRequest,
    ): SseEmitter {
        val text = request.checked()
        return stream.stream { progress, _ -> situations.post(Caller(companyId, email), situationId, text, progress).toDto() }
    }

    @PutMapping("/{situationId}/context")
    fun context(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID, @RequestBody request: ContextRequest) =
        situations.updateContext(Caller(companyId, email), situationId, request.contractType, request.location?.let(::HomeLocation)).toDto()

    @PutMapping("/{situationId}/context", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun contextStreamed(
        @CompanyId companyId: String,
        @UserEmail email: String,
        @PathVariable situationId: UUID,
        @RequestBody request: ContextRequest,
    ): SseEmitter {
        val location = request.location?.let(::HomeLocation)
        return stream.stream { progress, _ ->
            situations.updateContext(Caller(companyId, email), situationId, request.contractType, location, progress).toDto()
        }
    }

    @PutMapping("/{situationId}/messages/{messageId}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun feedback(
        @CompanyId companyId: String,
        @UserEmail email: String,
        @PathVariable situationId: UUID,
        @PathVariable messageId: UUID,
        @RequestBody request: FeedbackRequest,
    ) = situations.rate(Caller(companyId, email), situationId, messageId, request.rating)

    @PostMapping("/{situationId}/messages/{messageId}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun report(@CompanyId companyId: String, @UserEmail email: String, @PathVariable situationId: UUID, @PathVariable messageId: UUID) =
        situations.report(Caller(companyId, email), situationId, messageId)

    private companion object {
        const val MAX_QUERY = 200
    }
}

@RestController
@RequestMapping("/api/sources")
class SourceController(private val sources: SourceService) {
    @GetMapping("/{fileId}")
    fun source(
        @CompanyId companyId: String,
        @UserEmail email: String,
        @PathVariable fileId: UUID,
        @RequestParam(required = false) section: String?,
        @RequestParam(defaultValue = "false") translate: Boolean,
    ) = sources.source(Caller(companyId, email), fileId, section, translate).toDto()
}

/** Countries and subdivisions managers can choose in Welcome and Preferences. */
@RestController
@RequestMapping("/api/locations")
class LocationsController {
    @GetMapping
    fun locations() = HomeLocation.all().map { (country, locations) ->
        CountryLocationsDto(country, locations.map { CountryLocationsDto.Subdivision(it.code, it.name) })
    }
}

/** Admin preview of a version as a manager (10e); stateless, nothing stored. */
@RestController
@RequestMapping("/api/admin/policy")
class PreviewController(
    private val preview: PreviewService,
    private val sources: SourceService,
    private val stream: ReplyStream,
    private val clock: Clock,
) {
    @GetMapping("/versions/{versionId}/preview-locations")
    fun locations(@CompanyId companyId: String, @PathVariable versionId: UUID) =
        preview.locations(companyId, versionId).map { PreviewLocationDto(it.location.code, it.label, it.location.name) }

    @GetMapping("/files/{fileId}/source")
    fun source(
        @CompanyId companyId: String,
        @PathVariable fileId: UUID,
        @RequestParam(required = false) section: String?,
        @RequestParam(defaultValue = "false") translate: Boolean,
        @RequestParam(required = false) language: String?,
    ) = sources.adminSource(companyId, fileId, section, translate, language?.let(::language)).toDto()

    @PostMapping("/versions/{versionId}/preview")
    fun preview(@CompanyId companyId: String, @PathVariable versionId: UUID, @RequestBody request: PreviewRequest) =
        reply(companyId, versionId, request)

    @PostMapping("/versions/{versionId}/preview", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun previewStreamed(@CompanyId companyId: String, @PathVariable versionId: UUID, @RequestBody request: PreviewRequest): SseEmitter {
        validate(request)
        return stream.stream { progress, _ -> reply(companyId, versionId, request, progress) }
    }

    private fun reply(
        companyId: String,
        versionId: UUID,
        request: PreviewRequest,
        progress: (AssistStep) -> Unit = {},
    ): AssistantMessageDto {
        val (location, language, text) = validate(request)
        val reply = preview.preview(companyId, versionId, location, language, request.turns(), text, progress)
        return AssistantMessageDto(UUID.randomUUID(), clock.instant(), reply, feedback = null)
    }

    private fun validate(request: PreviewRequest) = Triple(
        HomeLocation(request.location),
        language(request.language),
        NewMessageRequest(request.text).checked(),
    )
}
