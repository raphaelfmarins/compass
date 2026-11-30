package ai.voxa.compass.controller

import ai.voxa.compass.IntegrationTest
import ai.voxa.compass.service.DirectoryRoleStore
import org.springframework.beans.factory.annotation.Autowired
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant

/**
 * Roles from each company's directory. Varanda (`config/customers/varanda.yml`) uses the configured demo groups with
 * `hr-team@varanda.example` as its admin group; Mawe uses Google, whose key is never available in tests.
 */
class DirectoryRolesApiTest : IntegrationTest() {
    @Autowired
    private lateinit var store: DirectoryRoleStore

    private val helena = "helena.costa@varanda.example"
    private val hrTeam = "hr-team@varanda.example"

    private fun bearer(company: String, email: String?, groups: List<String> = emptyList()) =
        "Bearer ${token(company, groups, email, Instant.now())}"

    @Test
    fun `members of the customer's admin groups are admins without any Cognito group`() {
        mvc.perform(get("/api/me/roles").header("Authorization", bearer("varanda", helena)))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.roles").value(contains("ADMIN")))
        mvc.perform(get("/api/admin/settings/manager-groups").header("Authorization", bearer("varanda", helena)))
            .andExpect(status().isOk)
    }

    @Test
    fun `people outside the admin groups are not admins`() {
        val ana = "ana.ribeiro@varanda.example"
        mvc.perform(get("/api/me/roles").header("Authorization", bearer("varanda", ana)))
            .andExpect(jsonPath("$.roles", empty<Any>()))
        mvc.perform(get("/api/admin/settings/manager-groups").header("Authorization", bearer("varanda", ana)))
            .andExpect(status().isForbidden)
    }

    @Test
    fun `an admin in an enabled manager group is both, from the next sign-in`() {
        val admin = bearer("varanda", helena)
        mvc.perform(
            post("/api/admin/settings/manager-groups").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("""{"email": "$hrTeam"}"""),
        ).andExpect(status().isCreated)
        try {
            mvc.perform(get("/api/me/roles").header("Authorization", bearer("varanda", helena)))
                .andExpect(jsonPath("$.roles").value(contains("ADMIN", "MANAGER")))
            mvc.perform(get("/api/me").header("Authorization", bearer("varanda", helena)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.onboarded").value(false))
        } finally {
            mvc.perform(delete("/api/admin/settings/manager-groups/$hrTeam").header("Authorization", admin))
                .andExpect(status().isNoContent)
        }
    }

    @Test
    fun `federated users get no role from Cognito groups`() {
        val ana = bearer("mawe", "ana@mawe.io", listOf("ADMIN", "MANAGER"))

        mvc.perform(get("/api/me/roles").header("Authorization", ana))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.roles", empty<Any>()))
        mvc.perform(get("/api/admin/policy").header("Authorization", ana)).andExpect(status().isForbidden)
    }

    @Test
    fun `a Google directory that cannot be read keeps the stored roles and answers 503 where it is needed`() {
        val bia = "bia@mawe.io"
        store.replaceAdmins("mawe", setOf(bia))

        mvc.perform(get("/api/me/roles").header("Authorization", bearer("mawe", bia)))
            .andExpect(jsonPath("$.roles").value(contains("ADMIN")))
        mvc.perform(get("/api/admin/settings/available-groups").header("Authorization", bearer("mawe", bia)))
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
    }

    @Test
    fun `demo users of a company with the configured directory keep their Cognito groups`() {
        mvc.perform(get("/api/me/roles").header("Authorization", bearer(companyId, "admin@varanda.example", listOf("ADMIN"))))
            .andExpect(jsonPath("$.roles").value(contains("ADMIN")))
    }

    @Test
    fun `a token without an email has no role`() {
        mvc.perform(get("/api/admin/policy").header("Authorization", bearer(companyId, null, listOf("ADMIN"))))
            .andExpect(status().isForbidden)
    }
}
