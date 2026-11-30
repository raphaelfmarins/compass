package ai.voxa.compass.controller

import ai.voxa.compass.IntegrationTest
import ai.voxa.compass.service.DirectoryRoleStore
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.empty
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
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

    @Autowired
    private lateinit var jdbc: JdbcClient

    private val helena = "helena.costa@varanda.example"
    private val ana = "ana.ribeiro@varanda.example"
    private val hrTeam = "hr-team@varanda.example"

    /** A token from a sign-in after any earlier directory check (auth_time has second precision). */
    private fun bearer(company: String, email: String?, groups: List<String> = emptyList(), signedInAt: Instant = Instant.now().plusSeconds(1)) =
        "Bearer ${token(company, groups, email, signedInAt)}"

    private fun roles(authorization: String) = mvc.perform(get("/api/me/roles").header("Authorization", authorization))

    @AfterEach
    fun forgetDirectoryRoles() {
        listOf("directory_admin", "directory_check").forEach { table ->
            jdbc.sql("DELETE FROM $table WHERE company_id IN ('varanda', 'mawe')").update()
        }
    }

    @Test
    fun `members of the customer's admin groups are admins without any Cognito group`() {
        roles(bearer("varanda", helena))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.roles").value(containsInAnyOrder("ADMIN")))
        mvc.perform(get("/api/admin/settings/manager-groups").header("Authorization", bearer("varanda", helena)))
            .andExpect(status().isOk)
    }

    @Test
    fun `people outside the admin groups are not admins`() {
        roles(bearer("varanda", ana)).andExpect(jsonPath("$.roles", empty<Any>()))
        mvc.perform(get("/api/admin/settings/manager-groups").header("Authorization", bearer("varanda", ana)))
            .andExpect(status().isForbidden)
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("FORBIDDEN"))
    }

    @Test
    fun `an admin removed from the admin groups loses the role at the next sign-in, and it stays lost`() {
        store.replaceAdmins("varanda", setOf(ana))
        store.saveCheck("varanda", ana, admin = true, at = Instant.now().minusSeconds(60))
        roles(bearer("varanda", ana, signedInAt = Instant.now().minusSeconds(120))).andExpect(jsonPath("$.roles").value(containsInAnyOrder("ADMIN")))

        roles(bearer("varanda", ana)).andExpect(jsonPath("$.roles", empty<Any>()))
        mvc.perform(get("/api/admin/settings/manager-groups").header("Authorization", bearer("varanda", ana)))
            .andExpect(status().isForbidden)
        roles(bearer("varanda", ana, signedInAt = Instant.now().minusSeconds(120))).andExpect(jsonPath("$.roles", empty<Any>()))
    }

    @Test
    fun `an admin in an enabled manager group is both, and only admin once the group is disabled`() {
        val admin = bearer("varanda", helena)
        mvc.perform(
            post("/api/admin/settings/manager-groups").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("""{"email": "$hrTeam"}"""),
        ).andExpect(status().isCreated)
        try {
            roles(bearer("varanda", helena)).andExpect(jsonPath("$.roles").value(containsInAnyOrder("ADMIN", "MANAGER")))
            mvc.perform(get("/api/me").header("Authorization", bearer("varanda", helena)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.onboarded").value(false))
        } finally {
            mvc.perform(delete("/api/admin/settings/manager-groups/$hrTeam").header("Authorization", admin))
                .andExpect(status().isNoContent)
        }
        roles(bearer("varanda", helena)).andExpect(jsonPath("$.roles").value(containsInAnyOrder("ADMIN")))
    }

    @Test
    fun `federated users get no role from Cognito groups`() {
        store.saveCheck("mawe", "ana@mawe.io", admin = false, at = Instant.now().plusSeconds(60))
        val ana = bearer("mawe", "ana@mawe.io", listOf("ADMIN", "MANAGER"))

        roles(ana).andExpect(status().isOk).andExpect(jsonPath("$.roles", empty<Any>()))
        mvc.perform(get("/api/admin/policy").header("Authorization", ana)).andExpect(status().isForbidden)
    }

    @Test
    fun `someone never checked gets 503 while their directory cannot be read`() {
        roles(bearer("mawe", "new.person@mawe.io"))
            .andExpect(status().isServiceUnavailable)
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("DIRECTORY_UNAVAILABLE"))
    }

    @Test
    fun `a Google directory that cannot be read keeps the stored roles and answers 503 where it is needed`() {
        val bia = "bia@mawe.io"
        store.replaceAdmins("mawe", setOf(bia))
        store.saveCheck("mawe", bia, admin = true, at = Instant.now().minusSeconds(60))

        roles(bearer("mawe", bia)).andExpect(jsonPath("$.roles").value(containsInAnyOrder("ADMIN")))
        mvc.perform(get("/api/admin/settings/available-groups").header("Authorization", bearer("mawe", bia)))
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("DIRECTORY_UNAVAILABLE"))
    }

    @Test
    fun `demo users of a company with the configured directory keep their Cognito groups`() {
        roles(bearer(companyId, "admin@varanda.example", listOf("ADMIN"))).andExpect(jsonPath("$.roles").value(containsInAnyOrder("ADMIN")))
    }

    @Test
    fun `a token without an email has no role`() {
        mvc.perform(get("/api/admin/policy").header("Authorization", bearer(companyId, null, listOf("ADMIN"))))
            .andExpect(status().isForbidden)
    }
}
