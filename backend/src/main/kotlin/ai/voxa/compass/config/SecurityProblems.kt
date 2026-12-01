package ai.voxa.compass.config

import ai.voxa.compass.controller.logDirectoryUnavailable
import ai.voxa.compass.controller.problemOf
import ai.voxa.compass.service.DirectoryUnavailableException
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.json.JsonMapper

/**
 * Problems raised in the security filters, before any controller: a denied request (403) and a directory that cannot
 * tell the roles of someone signing in for the first time (503 `DIRECTORY_UNAVAILABLE`, computed in the JWT converter).
 */
class SecurityProblems(private val json: JsonMapper) : OncePerRequestFilter(), AccessDeniedHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        try {
            chain.doFilter(request, response)
        } catch (e: DirectoryUnavailableException) {
            logDirectoryUnavailable(log, e)
            write(response, e)
        }
    }

    override fun handle(request: HttpServletRequest, response: HttpServletResponse, denied: AccessDeniedException) =
        write(response, denied)

    private fun write(response: HttpServletResponse, e: Exception) {
        val problem = problemOf(e)
        response.status = problem.status
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        json.writeValue(
            response.outputStream,
            mapOf("title" to problem.title, "status" to problem.status, "detail" to problem.detail) + problem.properties.orEmpty(),
        )
    }
}
