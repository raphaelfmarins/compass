package ai.voxa.compass.controller

import ai.voxa.compass.IntegrationTest
import ai.voxa.compass.service.ManagerAccessService
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class SettingsAdminApiTest : IntegrationTest() {
    @Autowired
    private lateinit var service: ManagerAccessService

    private val stores = "store-managers@varanda.example"
    private val directors = "regional-directors@varanda.example"

    private fun enable(email: String) = mvc.perform(
        post("/api/admin/settings/manager-groups").asAdmin()
            .contentType(MediaType.APPLICATION_JSON).content("""{"email": "$email"}"""),
    )

    @Test
    fun `available groups come from the directory and can be searched`() {
        mvc.perform(get("/api/admin/settings/available-groups").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$", hasSize<Any>(4)))

        mvc.perform(get("/api/admin/settings/available-groups").param("q", "regional").asAdmin())
            .andExpect(jsonPath("$[*].email").value(contains(directors)))
            .andExpect(jsonPath("$[0].name").value("Regional directors"))
            .andExpect(jsonPath("$[0].memberCount").value(3))
    }

    @Test
    fun `enabling a group syncs its members as invited managers`() {
        enable(stores)
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.email").value(stores))
            .andExpect(jsonPath("$.name").value("Store managers"))
            .andExpect(jsonPath("$.memberCount").value(3))
        enable(stores.uppercase()).andExpect(status().isCreated)

        mvc.perform(get("/api/admin/settings/manager-groups").asAdmin())
            .andExpect(jsonPath("$", hasSize<Any>(1)))
            .andExpect(jsonPath("$[0].memberCount").value(3))
        mvc.perform(get("/api/admin/settings/managers").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(20))
            .andExpect(jsonPath("$.items[0].name").value("Ana Ribeiro"))
            .andExpect(jsonPath("$.items[0].email").value("ana.ribeiro@varanda.example"))
            .andExpect(jsonPath("$.items[0].status").value("INVITED"))
            .andExpect(jsonPath("$.items[0].location").doesNotExist())
    }

    @Test
    fun `enabling a group missing from the directory is not found`() {
        enable("unknown@varanda.example").andExpect(status().isNotFound)
    }

    @Test
    fun `disabling a group removes managers who are in no other enabled group`() {
        enable(stores)
        enable(directors)

        mvc.perform(delete("/api/admin/settings/manager-groups/$stores").asAdmin()).andExpect(status().isNoContent)

        mvc.perform(get("/api/admin/settings/manager-groups").asAdmin())
            .andExpect(jsonPath("$[*].email").value(contains(directors)))
        mvc.perform(get("/api/admin/settings/managers").asAdmin())
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.items[*].name").value(contains("Claire Dubois", "David Carter", "Rafael Mendes")))
    }

    @Test
    fun `managers are paginated`() {
        enable(stores)
        enable(directors)

        mvc.perform(get("/api/admin/settings/managers").param("page", "1").param("size", "4").asAdmin())
            .andExpect(jsonPath("$.total").value(6))
            .andExpect(jsonPath("$.items", hasSize<Any>(2)))
        mvc.perform(get("/api/admin/settings/managers").param("page", "9").param("size", "100").asAdmin())
            .andExpect(jsonPath("$.items", hasSize<Any>(0)))
    }

    @Test
    fun `invalid page size is a bad request`() {
        mvc.perform(get("/api/admin/settings/managers").param("size", "101").asAdmin())
            .andExpect(status().isBadRequest)
        mvc.perform(get("/api/admin/settings/managers").param("page", "-1").asAdmin())
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `scheduled sync keeps managers in line with the directory`() {
        enable(stores)

        service.syncMembership(companyId)

        mvc.perform(get("/api/admin/settings/managers").asAdmin()).andExpect(jsonPath("$.total").value(3))
    }

    @Test
    fun `managers cannot change settings`() {
        mvc.perform(get("/api/admin/settings/manager-groups").asManager()).andExpect(status().isForbidden)
    }
}
