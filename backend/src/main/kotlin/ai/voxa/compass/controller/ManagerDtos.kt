package ai.voxa.compass.controller

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.access.Manager
import ai.voxa.compass.domain.access.ManagerStatus
import ai.voxa.compass.domain.access.Role
import ai.voxa.compass.domain.situation.AssistantMessage
import ai.voxa.compass.domain.situation.ManagerMessage
import ai.voxa.compass.domain.situation.ManagerSituation
import ai.voxa.compass.domain.situation.Rating
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.domain.situation.SituationGroup
import ai.voxa.compass.domain.situation.SituationListPage
import ai.voxa.compass.domain.situation.SituationOutcome
import ai.voxa.compass.domain.situation.SituationStatus
import ai.voxa.compass.domain.situation.SituationSummary
import ai.voxa.compass.domain.situation.group
import ai.voxa.compass.service.SourceDocument
import ai.voxa.compass.service.Speaker
import ai.voxa.compass.service.Turn
import com.fasterxml.jackson.annotation.JsonUnwrapped
import java.time.Instant
import java.util.UUID

data class MeDto(
    val name: String,
    val email: String,
    val status: ManagerStatus,
    val onboarded: Boolean,
    val language: String?,
    val location: String?,
)

data class RolesDto(val roles: List<Role>)

data class PreferencesRequest(val language: String, val location: String)

data class NewMessageRequest(val text: String) {
    /** The text, checked against the contract's limits. */
    fun checked(): String = text.trim().also { require(it.isNotEmpty() && it.length <= MAX_TEXT) { "The message must have 1 to $MAX_TEXT characters" } }

    companion object {
        const val MAX_TEXT = 4000
    }
}

data class UpdateSituationRequest(val title: String? = null, val pinned: Boolean? = null)

data class DoneRequest(val outcome: SituationOutcome)

data class FeedbackRequest(val rating: Rating)

data class ContextRequest(val contractType: String? = null, val location: String? = null)

data class CountryLocationsDto(val country: String, val subdivisions: List<Subdivision>) {
    data class Subdivision(val code: String, val name: String)
}

/** [name] is the subdivision's own name (e.g. São Paulo), for the confirmation once it is chosen. */
data class PreviewLocationDto(val location: String, val label: String, val name: String)

data class SituationSummaryDto(
    val id: UUID,
    val title: String,
    val route: Route?,
    val status: SituationStatus,
    val outcome: SituationOutcome?,
    val pinned: Boolean,
    val group: SituationGroup,
    val context: SituationContext,
    val createdAt: Instant,
    val lastActivityAt: Instant,
)

data class RouteCountsDto(val all: Int, val selfService: Int, val hrAlignment: Int, val hrEscalation: Int)

data class SituationPageDto(val items: List<SituationSummaryDto>, val nextCursor: String?, val total: Int, val counts: RouteCountsDto)

sealed interface MessageDto

data class ManagerMessageDto(val id: UUID, val text: String, val createdAt: Instant) : MessageDto {
    val role = "MANAGER"
}

data class FeedbackDto(val rating: Rating, val reported: Boolean)

/** An assistant reply: the reply's fields at the top level, as the contract's AssistantMessage. */
data class AssistantMessageDto(
    val id: UUID,
    val createdAt: Instant,
    @get:JsonUnwrapped val reply: Reply,
    val feedback: FeedbackDto?,
) : MessageDto {
    val role = "ASSISTANT"
}

data class SituationDetailDto(
    @get:JsonUnwrapped val summary: SituationSummaryDto,
    val messages: List<MessageDto>,
)

data class PreviewRequest(
    val location: String,
    val language: String,
    val text: String,
    val history: List<PreviewTurn> = emptyList(),
) {
    data class PreviewTurn(val role: Speaker, val text: String)

    fun turns(): List<Turn> {
        require(history.size <= MAX_HISTORY) { "At most $MAX_HISTORY earlier turns" }
        return history.map { Turn(it.role, it.text.take(MAX_TURN_TEXT)) }
    }

    private companion object {
        const val MAX_HISTORY = 40
        const val MAX_TURN_TEXT = 8000
    }
}

data class SourceDocumentDto(
    val fileId: UUID,
    val fileName: String,
    val title: String,
    val language: String?,
    val versionNumber: Int,
    val effectiveAt: Instant?,
    val sections: List<Section>,
    val translation: Translation?,
) {
    data class Section(val title: String?, val text: String, val cited: Boolean)

    data class Translation(val language: String, val text: String)
}

fun Manager.toDto() = MeDto(
    name = name,
    email = email,
    status = status,
    onboarded = language != null && homeLocation != null,
    language = language?.tag,
    location = homeLocation?.code,
)

fun SituationSummary.toDto() =
    SituationSummaryDto(id, title, route, status, outcome, pinned, group, context, createdAt, lastActivityAt)

fun SituationListPage.toDto() = SituationPageDto(
    items = items.map { it.toDto() },
    nextCursor = nextCursor,
    total = total,
    counts = RouteCountsDto(counts.all, counts.selfService, counts.hrAlignment, counts.hrEscalation),
)

fun AssistantMessage.toDto() = AssistantMessageDto(id, createdAt, reply, FeedbackDto(rating, reported))

fun ManagerSituation.toDto() = SituationDetailDto(
    summary = summary.toDto(),
    messages = messages.map {
        when (it) {
            is ManagerMessage -> ManagerMessageDto(it.id, it.text, it.createdAt)
            is AssistantMessage -> it.toDto()
        }
    },
)

fun SourceDocument.toDto() = SourceDocumentDto(
    fileId = fileId,
    fileName = fileName,
    title = title,
    language = language,
    versionNumber = versionNumber,
    effectiveAt = effectiveAt,
    sections = parts.map { SourceDocumentDto.Section(it.title, it.text, it.cited) },
    translation = translation?.let { SourceDocumentDto.Translation(it.language.tag, it.text) },
)

fun language(tag: String): Language = Language.fromTag(tag)
