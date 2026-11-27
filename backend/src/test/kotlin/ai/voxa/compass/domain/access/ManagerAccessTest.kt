package ai.voxa.compass.domain.access

import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ManagerAccessTest {
    private val access = ManagerAccess("acme")
    private val stores = "store-managers@acme.com"
    private val offices = "office-leads@acme.com"

    @Nested
    inner class Groups {
        @Test
        fun `enabling a group twice is a no-op`() {
            access.enableGroup(stores)
            access.enableGroup(" Store-Managers@ACME.com ")

            assertEquals(setOf(stores), access.enabledGroups)
        }

        @Test
        fun `disabling a group removes it`() {
            access.enableGroup(stores)

            access.disableGroup(stores)

            assertEquals(emptySet(), access.enabledGroups)
        }

        @Test
        fun `group must be an email`() {
            assertThrows<IllegalArgumentException> { access.enableGroup("store managers") }
        }

        @Test
        fun `disabling a group revokes managers who are in no other enabled group`() {
            access.enableGroup(stores)
            access.enableGroup(offices)
            access.syncMembership(mapOf(stores to setOf("ana@acme.com", "bob@acme.com"), offices to setOf("bob@acme.com")))

            access.disableGroup(stores)

            assertEquals(ManagerStatus.REVOKED, access.manager("ana@acme.com")!!.status)
            assertEquals(ManagerStatus.INVITED, access.manager("bob@acme.com")!!.status)
        }
    }

    @Nested
    inner class Sync {
        @Test
        fun `members of enabled groups become invited managers`() {
            access.enableGroup(stores)
            access.enableGroup(offices)

            access.syncMembership(mapOf(stores to setOf("Ana@acme.com"), offices to setOf("ana@acme.com", "bob@acme.com")))

            assertEquals(listOf("ana@acme.com", "bob@acme.com"), access.managers.map { it.email })
            assertEquals(setOf(ManagerStatus.INVITED), access.managers.map { it.status }.toSet())
        }

        @Test
        fun `members of groups that are not enabled are ignored`() {
            access.enableGroup(stores)

            access.syncMembership(mapOf(offices to setOf("bob@acme.com")))

            assertEquals(emptyList(), access.managers)
        }

        @Test
        fun `people no longer in any enabled group are revoked`() {
            access.enableGroup(stores)
            access.syncMembership(mapOf(stores to setOf("ana@acme.com", "bob@acme.com")))

            access.syncMembership(mapOf(stores to setOf("bob@acme.com")))

            assertEquals(ManagerStatus.REVOKED, access.manager("ana@acme.com")!!.status)
            assertEquals(ManagerStatus.INVITED, access.manager("bob@acme.com")!!.status)
        }

        @Test
        fun `existing managers keep their status and preferences`() {
            access.enableGroup(stores)
            access.syncMembership(mapOf(stores to setOf("ana@acme.com")))
            access.signIn("ana@acme.com").updatePreferences(Language.PT_BR, HomeLocation("BR-SP"))

            access.syncMembership(mapOf(stores to setOf("ana@acme.com")))

            val ana = access.manager("ana@acme.com")!!
            assertEquals(ManagerStatus.ACTIVE, ana.status)
            assertEquals(Language.PT_BR, ana.language)
        }

        @Test
        fun `returning managers regain access with their previous preferences`() {
            access.enableGroup(stores)
            access.syncMembership(mapOf(stores to setOf("ana@acme.com", "bob@acme.com")))
            access.signIn("ana@acme.com").updatePreferences(Language.FR_FR, HomeLocation("FR-IDF"))
            access.syncMembership(mapOf(stores to emptySet()))

            access.syncMembership(mapOf(stores to setOf("ana@acme.com", "bob@acme.com")))

            assertEquals(ManagerStatus.ACTIVE, access.manager("ana@acme.com")!!.status)
            assertEquals(ManagerStatus.INVITED, access.manager("bob@acme.com")!!.status)
        }
    }

    @Nested
    inner class SignIn {
        @Test
        fun `invited and active managers can sign in`() {
            access.enableGroup(stores)
            access.syncMembership(mapOf(stores to setOf("ana@acme.com")))

            val ana = access.signIn("ANA@acme.com")
            ana.updatePreferences(Language.EN_US, HomeLocation("US-TX"))

            assertEquals(ana, access.signIn("ana@acme.com"))
        }

        @Test
        fun `revoked managers cannot sign in`() {
            access.enableGroup(stores)
            access.syncMembership(mapOf(stores to setOf("ana@acme.com")))
            access.syncMembership(emptyMap())

            assertThrows<IllegalStateException> { access.signIn("ana@acme.com") }
        }

        @Test
        fun `unknown people cannot sign in`() {
            assertNull(access.manager("eve@acme.com"))
            assertThrows<IllegalStateException> { access.signIn("eve@acme.com") }
        }
    }
}
