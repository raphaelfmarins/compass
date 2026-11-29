package ai.voxa.compass.config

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
import org.springframework.security.web.SecurityFilterChain

const val ADMIN_ROLE = "ADMIN"

@Configuration
class SecurityConfig(private val properties: SecurityProperties) {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain = http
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
        .oauth2ResourceServer { it.jwt { jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()) } }
        .build()

    /** Roles come from a configurable claim; each value becomes ROLE_<VALUE>. */
    fun jwtAuthenticationConverter() = Converter<Jwt, AbstractAuthenticationToken> { jwt ->
        val roles = jwt.getClaimAsStringList(properties.rolesClaim).orEmpty()
        JwtAuthenticationToken(jwt, roles.map { SimpleGrantedAuthority("ROLE_${it.uppercase()}") })
    }
}
