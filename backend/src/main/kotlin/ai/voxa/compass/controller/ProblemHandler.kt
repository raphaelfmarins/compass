package ai.voxa.compass.controller

import ai.voxa.compass.service.NotFoundException
import ai.voxa.compass.service.UnsupportedFileTypeException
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

    @ExceptionHandler
    fun unsupportedFile(e: UnsupportedFileTypeException) = problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.message)

    @ExceptionHandler
    fun conflict(e: IllegalStateException) = problem(HttpStatus.CONFLICT, e.message)

    @ExceptionHandler
    fun badRequest(e: IllegalArgumentException) = problem(HttpStatus.BAD_REQUEST, e.message)

    @ExceptionHandler
    fun forbidden(e: AccessDeniedException) = problem(HttpStatus.FORBIDDEN, e.message)

    private fun problem(status: HttpStatus, detail: String?) = ProblemDetail.forStatusAndDetail(status, detail)
}
