package ai.voxa.compass.controller

import ai.voxa.compass.config.SecurityProperties
import org.springframework.core.MethodParameter
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer

/** Injects the caller's company (tenant) id, read from the token. */
@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class CompanyId

/** Injects the caller's email, read from the token; required. */
@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class UserEmail

/** Injects the caller's display name, read from the token; null when the token has none. */
@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class UserName

@Component
class TokenClaimResolver(private val properties: SecurityProperties) : HandlerMethodArgumentResolver {
    override fun supportsParameter(parameter: MethodParameter) =
        parameter.hasParameterAnnotation(CompanyId::class.java) ||
            parameter.hasParameterAnnotation(UserName::class.java) ||
            parameter.hasParameterAnnotation(UserEmail::class.java)

    override fun resolveArgument(
        parameter: MethodParameter,
        mavContainer: ModelAndViewContainer?,
        webRequest: NativeWebRequest,
        binderFactory: WebDataBinderFactory?,
    ): String? {
        val token = (SecurityContextHolder.getContext().authentication as? JwtAuthenticationToken)?.token
        return when {
            parameter.hasParameterAnnotation(UserName::class.java) -> token?.claim(properties.nameClaim)
            parameter.hasParameterAnnotation(UserEmail::class.java) ->
                token?.claim(properties.emailClaim) ?: throw AccessDeniedException("Token has no email")
            else -> token?.claim(properties.companyClaim) ?: throw AccessDeniedException("Token has no company")
        }
    }

    private fun Jwt.claim(name: String): String? = getClaimAsString(name)?.takeIf { it.isNotBlank() }
}
