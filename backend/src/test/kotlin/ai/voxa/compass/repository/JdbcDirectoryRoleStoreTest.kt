package ai.voxa.compass.repository

import ai.voxa.compass.IntegrationTest
import ai.voxa.compass.service.DirectoryRoleStore
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JdbcDirectoryRoleStoreTest : IntegrationTest() {
    @Autowired
    private lateinit var store: DirectoryRoleStore

    private val at = Instant.parse("2026-11-30T10:00:00.123Z")

    @Test
    fun `the access sync replaces the company's admins, case-insensitively`() {
        store.replaceAdmins(companyId, setOf("A@x.io", "b@x.io"))
        store.replaceAdmins(companyId, setOf("b@x.io", "B@X.io"))

        assertFalse(store.isAdmin(companyId, "a@x.io"))
        assertTrue(store.isAdmin(companyId, " B@X.io "))
        assertFalse(store.isAdmin("other-$companyId", "b@x.io"))
    }

    @Test
    fun `a check stores the admin role and moves its time forward`() {
        assertNull(store.checkedAt(companyId, "ana@x.io"))

        store.saveCheck(companyId, "Ana@x.io", admin = true, at = at)
        assertTrue(store.isAdmin(companyId, "ana@x.io"))
        assertEquals(at.truncatedTo(ChronoUnit.MICROS), store.checkedAt(companyId, "ana@x.io"))

        store.saveCheck(companyId, "ana@x.io", admin = false, at = at.plusSeconds(60))
        assertFalse(store.isAdmin(companyId, "ana@x.io"))
        assertEquals(at.plusSeconds(60), store.checkedAt(companyId, "ANA@x.io"))
    }
}
