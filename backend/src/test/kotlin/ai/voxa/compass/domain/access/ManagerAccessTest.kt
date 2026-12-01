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
            access.enableGroup(stores, "Group")
            access.enableGroup(" Store-Managers@ACME.com ", "Group")

            assertEquals(setOf(stores), access.enabledGroups)
        }

        @Test
        fun `disabling a group removes it`() {
            access.enableGroup(stores, "Group")

            access.disableGroup(stores)

            assertEquals(emptySet(), access.enabledGroups)
        }

        @Test
        fun `group must be an email`() {
            assertThrows<IllegalArgumentException> { access.enableGroup("store managers", "Group") }
        }

        @Test
        fun `disabling a group revokes managers who are in no other enabled group`() {
            access.enableGroup(stores, "Group")
            access.enableGroup(offices, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com", "bob@acme.com"), offices to members("bob@acme.com")))

            access.disableGroup(stores)

            assertEquals(ManagerStatus.REVOKED, access.manager("ana@acme.com")!!.status)
            assertEquals(ManagerStatus.INVITED, access.manager("bob@acme.com")!!.status)
        }

        @Test
        fun `enabling a group again updates its name`() {
            access.enableGroup(stores, "Stores")

            access.enableGroup(stores, "Store managers")

            assertEquals(listOf(ManagerGroup(stores, "Store managers")), access.groups)
        }

        @Test
        fun `member count is the number of managers currently in the group`() {
            access.enableGroup(stores, "Stores")
            access.enableGroup(offices, "Offices")
            access.syncMembership(mapOf(stores to members("ana@acme.com", "bob@acme.com"), offices to members("bob@acme.com")))

            assertEquals(2, access.memberCount(stores))
            assertEquals(1, access.memberCount(offices))
            assertEquals(0, access.memberCount("unknown@acme.com"))
        }
    }

    @Test
    fun `sync refreshes manager names from the directory`() {
        access.enableGroup(stores, "Stores")
        access.syncMembership(mapOf(stores to setOf(Member("ana@acme.com", "Ana"))))

        access.syncMembership(mapOf(stores to setOf(Member("ana@acme.com", "Ana Souza"))))

        assertEquals("Ana Souza", access.manager("ana@acme.com")!!.name)
    }

    @Test
    fun `rehydrated access keeps groups, managers and their status`() {
        val ana = Manager.rehydrate(
            "ana@acme.com", "Ana", ManagerStatus.ACTIVE, Language.PT_BR, HomeLocation("BR-SP"), setOf(stores),
        )

        val stored = ManagerAccess.rehydrate("acme", listOf(ManagerGroup(stores, "Stores")), listOf(ana))

        assertEquals(setOf(stores), stored.enabledGroups)
        assertEquals(ManagerStatus.ACTIVE, stored.manager("ana@acme.com")!!.status)
        assertEquals(1, stored.memberCount(stores))
    }

    @Nested
    inner class Sync {
        @Test
        fun `members of enabled groups become invited managers`() {
            access.enableGroup(stores, "Group")
            access.enableGroup(offices, "Group")

            access.syncMembership(mapOf(stores to members("Ana@acme.com"), offices to members("ana@acme.com", "bob@acme.com")))

            assertEquals(listOf("ana@acme.com", "bob@acme.com"), access.managers.map { it.email })
            assertEquals(setOf(ManagerStatus.INVITED), access.managers.map { it.status }.toSet())
        }

        @Test
        fun `members of groups that are not enabled are ignored`() {
            access.enableGroup(stores, "Group")

            access.syncMembership(mapOf(offices to members("bob@acme.com")))

            assertEquals(emptyList(), access.managers)
        }

        @Test
        fun `people no longer in any enabled group are revoked`() {
            access.enableGroup(stores, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com", "bob@acme.com")))

            access.syncMembership(mapOf(stores to members("bob@acme.com")))

            assertEquals(ManagerStatus.REVOKED, access.manager("ana@acme.com")!!.status)
            assertEquals(ManagerStatus.INVITED, access.manager("bob@acme.com")!!.status)
        }

        @Test
        fun `existing managers keep their status and preferences`() {
            access.enableGroup(stores, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com")))
            access.signIn("ana@acme.com").updatePreferences(Language.PT_BR, HomeLocation("BR-SP"))

            access.syncMembership(mapOf(stores to members("ana@acme.com")))

            val ana = access.manager("ana@acme.com")!!
            assertEquals(ManagerStatus.ACTIVE, ana.status)
            assertEquals(Language.PT_BR, ana.language)
        }

        @Test
        fun `returning managers regain access with their previous preferences`() {
            access.enableGroup(stores, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com", "bob@acme.com")))
            access.signIn("ana@acme.com").updatePreferences(Language.FR_FR, HomeLocation("FR-IDF"))
            access.syncMembership(mapOf(stores to emptySet()))

            access.syncMembership(mapOf(stores to members("ana@acme.com", "bob@acme.com")))

            assertEquals(ManagerStatus.ACTIVE, access.manager("ana@acme.com")!!.status)
            assertEquals(ManagerStatus.INVITED, access.manager("bob@acme.com")!!.status)
        }
    }

    @Nested
    inner class SignIn {
        @Test
        fun `invited and active managers can sign in`() {
            access.enableGroup(stores, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com")))

            val ana = access.signIn("ANA@acme.com")
            ana.updatePreferences(Language.EN_US, HomeLocation("US-TX"))

            assertEquals(ana, access.signIn("ana@acme.com"))
        }

        @Test
        fun `revoked managers cannot sign in`() {
            access.enableGroup(stores, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com")))
            access.syncMembership(emptyMap())

            assertThrows<IllegalStateException> { access.signIn("ana@acme.com") }
        }

        @Test
        fun `unknown people cannot sign in`() {
            assertNull(access.manager("eve@acme.com"))
            assertThrows<IllegalStateException> { access.signIn("eve@acme.com") }
        }
    }

    @Nested
    inner class SyncMember {
        @Test
        fun `a person who joined an enabled group becomes an invited manager`() {
            access.enableGroup(stores, "Group")

            access.syncMember(Member(" Ana@ACME.com ", "Ana"), setOf(stores.uppercase(), "other@acme.com"))

            val ana = access.manager("ana@acme.com")!!
            assertEquals("Ana", ana.name)
            assertEquals(setOf(stores), ana.groups)
            assertEquals(ManagerStatus.INVITED, ana.status)
        }

        @Test
        fun `a person in no enabled group is not added`() {
            access.enableGroup(stores, "Group")

            access.syncMember(Member("eve@acme.com", "Eve"), setOf("other@acme.com"))

            assertNull(access.manager("eve@acme.com"))
        }

        @Test
        fun `a manager who left every enabled group is revoked, and comes back with their profile`() {
            access.enableGroup(stores, "Group")
            access.enableGroup(offices, "Group")
            access.syncMembership(mapOf(stores to members("ana@acme.com")))
            access.manager("ana@acme.com")!!.updatePreferences(Language.EN_US, HomeLocation("BR-SP"))

            access.syncMember(Member("ana@acme.com", "Ana"), emptySet())
            assertEquals(ManagerStatus.REVOKED, access.manager("ana@acme.com")!!.status)

            access.syncMember(Member("ana@acme.com", "Ana"), setOf(offices))
            assertEquals(ManagerStatus.ACTIVE, access.manager("ana@acme.com")!!.status)
            assertEquals(setOf(offices), access.manager("ana@acme.com")!!.groups)
        }
    }
}
