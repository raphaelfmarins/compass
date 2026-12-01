package ai.voxa.compass.controller

import ai.voxa.compass.domain.StateConflict
import ai.voxa.compass.domain.assist.AnswerUnavailableException
import ai.voxa.compass.domain.policy.RejectionReason
import ai.voxa.compass.service.DirectoryUnavailableException
import ai.voxa.compass.service.FileRejectedException
import ai.voxa.compass.service.ForbiddenException
import ai.voxa.compass.service.NotFoundException
import ai.voxa.compass.service.PublishUnavailableException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

/**
 * RFC 9457 problems with a stable `code` member, the only thing clients branch on: the web owns all copy, so
 * `detail` is for developers. The code is the status name unless the case needs its own ([StateConflict.Code],
 * [FILE_REJECTED], [ANSWER_UNAVAILABLE], [PUBLISH_UNAVAILABLE]).
 */
fun problemOf(e: Exception): ProblemDetail = when (e) {
    is NotFoundException -> problem(HttpStatus.NOT_FOUND, e.message)
    is FileRejectedException -> problem(statusOf(e.reason), e.message, FILE_REJECTED).apply { setProperty("reason", e.reason.name) }
    is StateConflict -> problem(HttpStatus.CONFLICT, e.message, e.code.name)
    is IllegalArgumentException -> problem(HttpStatus.BAD_REQUEST, e.message)
    is AccessDeniedException, is ForbiddenException -> problem(HttpStatus.FORBIDDEN, e.message)
    is AnswerUnavailableException -> problem(HttpStatus.SERVICE_UNAVAILABLE, "The answer model is unavailable", ANSWER_UNAVAILABLE)
    is PublishUnavailableException -> problem(HttpStatus.SERVICE_UNAVAILABLE, e.message, PUBLISH_UNAVAILABLE)
    is DirectoryUnavailableException -> problem(HttpStatus.SERVICE_UNAVAILABLE, e.message, DIRECTORY_UNAVAILABLE)
    else -> problem(HttpStatus.INTERNAL_SERVER_ERROR, null)
}

const val FILE_REJECTED = "FILE_REJECTED"
const val ANSWER_UNAVAILABLE = "ANSWER_UNAVAILABLE"
const val PUBLISH_UNAVAILABLE = "PUBLISH_UNAVAILABLE"
const val DIRECTORY_UNAVAILABLE = "DIRECTORY_UNAVAILABLE"

/**
 * Logs an unreadable directory for the team: company, cause type, Google's HTTP status and what is wrong with the
 * directory secret, never personal data or the secret's content.
 */
fun logDirectoryUnavailable(log: Logger, e: DirectoryUnavailableException) =
    log.error(
        "event=directory_unavailable company={} cause={} status={} problem={}",
        e.companyId,
        e.cause?.javaClass?.name,
        (e.cause as? RestClientResponseException)?.statusCode?.value(),
        e.secretProblem,
    )

/** Too large and unsupported types have their own statuses; the other checks reject the content. */
private fun statusOf(reason: RejectionReason) = when (reason) {
    RejectionReason.TOO_LARGE -> HttpStatus.CONTENT_TOO_LARGE
    RejectionReason.UNSUPPORTED_TYPE -> HttpStatus.UNSUPPORTED_MEDIA_TYPE
    else -> HttpStatus.UNPROCESSABLE_CONTENT
}

private fun problem(status: HttpStatus, detail: String?, code: String = status.name) =
    ProblemDetail.forStatusAndDetail(status, detail).apply { setProperty("code", code) }

/** Expected failures map to their status; anything else is a bug: 500, logged without messages that may hold data. */
@RestControllerAdvice
class ProblemHandler : ResponseEntityExceptionHandler() {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(
        NotFoundException::class, FileRejectedException::class, StateConflict::class, IllegalArgumentException::class,
        AccessDeniedException::class, ForbiddenException::class, AnswerUnavailableException::class, PublishUnavailableException::class,
    )
    fun expected(e: Exception) = problemOf(e)

    /** The customer must fix their directory setup (docs/customer-onboarding.md); logged with the cause type only. */
    @ExceptionHandler
    fun directoryUnavailable(e: DirectoryUnavailableException): ProblemDetail {
        logDirectoryUnavailable(log, e)
        return problemOf(e)
    }

    @ExceptionHandler
    fun unexpected(e: Exception): ProblemDetail {
        log.error("Request failed: {} at {}", e.javaClass.name, e.stackTrace.firstOrNull())
        return problemOf(e)
    }

    /** Spring's own errors (validation, unreadable body, unsupported media type, upload too large…) get a code too. */
    override fun handleExceptionInternal(
        ex: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val response = super.handleExceptionInternal(ex, body, headers, statusCode, request)
        (response?.body as? ProblemDetail)?.let { problem ->
            if (problem.properties?.containsKey("code") != true) {
                problem.setProperty("code", HttpStatus.resolve(statusCode.value())?.name ?: statusCode.value().toString())
            }
        }
        return response
    }
}
