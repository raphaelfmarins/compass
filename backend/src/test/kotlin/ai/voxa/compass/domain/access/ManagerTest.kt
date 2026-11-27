package ai.voxa.compass.domain.access

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ManagerTest {
    private val stores = "store-managers@acme.com"

    private fun invitedManager(): Manager {
        val access = ManagerAccess("acme")
        access.enableGroup(stores, "Group")
        access.syncMembership(mapOf(stores to members("ana@acme.com")))
        return access.manager("ana@acme.com")!!
    }

    @Test
    fun `new manager is invited without preferences`() {
        val manager = invitedManager()

        assertEquals(ManagerStatus.INVITED, manager.status)
        assertNull(manager.language)
        assertNull(manager.homeLocation)
    }

    @Test
    fun `setting preferences on first sign-in activates the manager`() {
        val manager = invitedManager()

        manager.updatePreferences(Language.PT_BR, HomeLocation("BR-SP"))

        assertEquals(ManagerStatus.ACTIVE, manager.status)
        assertEquals(Language.PT_BR, manager.language)
        assertEquals(HomeLocation("BR-SP"), manager.homeLocation)
    }

    @Test
    fun `active manager can change preferences`() {
        val manager = invitedManager()
        manager.updatePreferences(Language.PT_BR, HomeLocation("BR-SP"))

        manager.updatePreferences(Language.FR_FR, HomeLocation("FR-ARA"))

        assertEquals(Language.FR_FR, manager.language)
        assertEquals(HomeLocation("FR-ARA"), manager.homeLocation)
    }

    @Test
    fun `revoked manager cannot change preferences`() {
        val access = ManagerAccess("acme")
        access.enableGroup(stores, "Group")
        access.syncMembership(mapOf(stores to members("ana@acme.com")))
        access.syncMembership(emptyMap())

        assertThrows<IllegalStateException> {
            access.manager("ana@acme.com")!!.updatePreferences(Language.EN_US, HomeLocation("US-TX"))
        }
    }
}
