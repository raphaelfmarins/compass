package ai.voxa.compass.domain.access

import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CustomerTest {
    private val google = DirectorySettings(DirectoryProvider.GOOGLE, credentialsSecret = "compass/directory/mawe")

    private fun customer(
        id: String = "mawe",
        domains: List<String> = listOf("mawe.io"),
        adminGroups: List<String> = listOf("admin@mawe.io"),
        directory: DirectorySettings = google,
    ) = Customer(id, "Mawe", domains, adminGroups, directory)

    @Nested
    inner class Validation {
        @Test
        fun `a valid customer keeps its settings`() {
            val customer = customer()

            assertEquals("my_customer", customer.directory.customer)
            assertFalse(customer.trustsTokenGroups)
        }

        @Test
        fun `the configured directory trusts the demo users' token groups`() {
            assertTrue(customer(directory = DirectorySettings(DirectoryProvider.CONFIGURED)).trustsTokenGroups)
        }

        @Test
        fun `id is a lowercase slug`() {
            assertThrows<IllegalArgumentException> { customer(id = "Mawe Inc") }
        }

        @Test
        fun `needs an email domain`() {
            assertThrows<IllegalArgumentException> { customer(domains = emptyList()) }
        }

        @Test
        fun `admin groups are emails`() {
            assertThrows<IllegalArgumentException> { customer(adminGroups = listOf("admins")) }
        }

        @Test
        fun `a Google directory needs a credentials secret`() {
            assertThrows<IllegalArgumentException> { DirectorySettings(DirectoryProvider.GOOGLE, "admin@mawe.io") }
        }

        @Test
        fun `a Google directory's admin subject is optional (it lives in the secret), but an email when set`() {
            assertEquals("", DirectorySettings(DirectoryProvider.GOOGLE, credentialsSecret = "s").adminSubject)
            assertThrows<IllegalArgumentException> { DirectorySettings(DirectoryProvider.GOOGLE, "admins", credentialsSecret = "s") }
        }
    }

    @Nested
    inner class Roles {
        @Test
        fun `directory members get their roles, and a person can be both`() {
            assertEquals(setOf(Role.ADMIN), rolesOf(admin = true, manager = false, tokenGroups = emptyList(), trustTokenGroups = false))
            assertEquals(setOf(Role.MANAGER), rolesOf(admin = false, manager = true, tokenGroups = emptyList(), trustTokenGroups = false))
            assertEquals(setOf(Role.ADMIN, Role.MANAGER), rolesOf(admin = true, manager = true, tokenGroups = emptyList(), trustTokenGroups = false))
        }

        @Test
        fun `token groups count only where trusted, case-insensitively, ignoring unknown groups`() {
            assertEquals(setOf(Role.ADMIN), rolesOf(admin = false, manager = false, tokenGroups = listOf("admin", "other"), trustTokenGroups = true))
            assertEquals(emptySet(), rolesOf(admin = false, manager = false, tokenGroups = listOf("ADMIN", "MANAGER"), trustTokenGroups = false))
        }
    }

    @Nested
    inner class DirectoryCheck {
        private val now = Instant.parse("2026-11-30T10:00:00Z")

        @Test
        fun `asks the directory for a person never checked`() {
            assertTrue(needsDirectoryCheck(checkedAt = null, signedInAt = now))
            assertTrue(needsDirectoryCheck(checkedAt = null, signedInAt = null))
        }

        @Test
        fun `asks again after a new sign-in only`() {
            assertTrue(needsDirectoryCheck(checkedAt = now.minusSeconds(60), signedInAt = now))
            assertFalse(needsDirectoryCheck(checkedAt = now.plusSeconds(60), signedInAt = now))
            assertFalse(needsDirectoryCheck(checkedAt = now, signedInAt = null))
        }
    }
}
