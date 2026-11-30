package ai.voxa.compass.config

import ai.voxa.compass.service.DirectoryRoleService
import ai.voxa.compass.service.SignedInUser
import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
import org.springframework.security.web.SecurityFilterChain
import tools.jackson.databind.json.JsonMapper

const val ADMIN_ROLE = "ADMIN"

@Configuration
class SecurityConfig(
    private val properties: SecurityProperties,
    private val roles: DirectoryRoleService,
    private val json: JsonMapper,
) {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        val problems = SecurityProblems(json)
        return http
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers("/actuator/health/**").permitAll()
                    .requestMatchers("/api/admin/**").hasRole(ADMIN_ROLE)
                    // Manager endpoints: the service checks that the caller is a manager of the company.
                    .requestMatchers("/api/me", "/api/me/**", "/api/situations", "/api/situations/**", "/api/sources/**").authenticated()
                    .requestMatchers("/api/locations").authenticated()
                    .anyRequest().denyAll()
            }
            .oauth2ResourceServer {
                it.jwt { jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()) }
                it.accessDeniedHandler(problems)
            }
            .addFilterBefore(problems, BearerTokenAuthenticationFilter::class.java)
            .build()
    }

    /**
     * Roles come from the company's directory ([DirectoryRoleService]); each becomes ROLE_<ROLE>. A token without a
     * company or email gets no role.
     */
    fun jwtAuthenticationConverter() = Converter<Jwt, AbstractAuthenticationToken> { jwt ->
        val companyId = jwt.text(properties.companyClaim)
        val email = jwt.text(properties.emailClaim)
        val granted = if (companyId == null || email == null) {
            emptySet()
        } else {
            roles.roles(
                SignedInUser(
                    companyId = companyId,
                    email = email,
                    name = jwt.text(properties.nameClaim),
                    signedInAt = jwt.getClaimAsInstant(AUTH_TIME),
                    tokenGroups = jwt.getClaimAsStringList(properties.rolesClaim).orEmpty(),
                ),
            )
        }
        JwtAuthenticationToken(jwt, granted.map { SimpleGrantedAuthority("ROLE_${it.name}") })
    }

    private fun Jwt.text(claim: String): String? = getClaimAsString(claim)?.takeIf { it.isNotBlank() }

    private companion object {
        /** When the user signed in; kept across token refreshes (Cognito). */
        const val AUTH_TIME = "auth_time"
    }
}
