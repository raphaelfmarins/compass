package ai.voxa.compass.controller

import ai.voxa.compass.domain.assist.AnswerUnavailableException
import ai.voxa.compass.service.FileRejectedException
import ai.voxa.compass.service.ForbiddenException
import ai.voxa.compass.service.NotFoundException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

/** Maps errors to RFC 9457 problem responses. Domain rule violations are conflicts; invalid input is a bad request. */
@RestControllerAdvice
class ProblemHandler : ResponseEntityExceptionHandler() {
    @ExceptionHandler
    fun notFound(e: NotFoundException) = problem(HttpStatus.NOT_FOUND, e.message)

    /** A rejected upload carries its reason, so the web app can say why ("Not accepted: contains macros"). */
    @ExceptionHandler
    fun rejected(e: FileRejectedException) = problem(HttpStatus.UNPROCESSABLE_CONTENT, e.message).apply {
        title = "File not accepted"
        setProperty("reason", e.reason.name)
    }

    @ExceptionHandler
    fun conflict(e: IllegalStateException) = problem(HttpStatus.CONFLICT, e.message)

    @ExceptionHandler
    fun badRequest(e: IllegalArgumentException) = problem(HttpStatus.BAD_REQUEST, e.message)

    @ExceptionHandler
    fun forbidden(e: AccessDeniedException) = problem(HttpStatus.FORBIDDEN, e.message)

    @ExceptionHandler
    fun notAManager(e: ForbiddenException) = problem(HttpStatus.FORBIDDEN, e.message)

    /** The answer model or embeddings are unavailable or returned no usable answer; the manager can retry. */
    @ExceptionHandler
    fun unavailable(e: AnswerUnavailableException) = problem(HttpStatus.SERVICE_UNAVAILABLE, "Compass could not answer right now. Try again.")

    private fun problem(status: HttpStatus, detail: String?) = ProblemDetail.forStatusAndDetail(status, detail)
}
