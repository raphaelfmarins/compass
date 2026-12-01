package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Customer
import ai.voxa.compass.domain.access.DirectoryProvider
import ai.voxa.compass.domain.access.DirectorySettings
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.domain.access.Role
import ai.voxa.compass.domain.policy.MutableClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals

class DirectoryRoleServiceTest {
    private val now = Instant.parse("2026-11-30T10:00:00Z")
    private val mawe = Customer(
        "mawe", "Mawe", listOf("mawe.io"), listOf("admin@mawe.io"),
        DirectorySettings(DirectoryProvider.GOOGLE, "it@mawe.io", credentialsSecret = "compass/directory/mawe"),
    )
    private val varanda = Customer("varanda", "Varanda", listOf("varanda.example"), emptyList(), DirectorySettings(DirectoryProvider.CONFIGURED))
    private val customers = object : Customers {
        override fun find(companyId: String) = listOf(mawe, varanda).firstOrNull { it.id == companyId }

        override fun all() = listOf(mawe, varanda)
    }
    private val directory = mockk<DirectoryGroups>()
    private val store = mockk<DirectoryRoleStore>(relaxed = true)
    private val managers = mockk<ManagerAccessService>(relaxed = true)
    private val clock = MutableClock(now)
    private val service = DirectoryRoleService(customers, directory, store, managers, clock)

    private fun user(company: String = "mawe", signedInAt: Instant? = now, groups: List<String> = emptyList()) =
        SignedInUser(company, "ana@mawe.io", "Ana", signedInAt, groups)

    @Test
    fun `the first request after a sign-in reads the directory and stores the result`() {
        every { store.checkedAt("mawe", "ana@mawe.io") } returns now.minusSeconds(3600)
        every { directory.isMember("mawe", "admin@mawe.io", "ana@mawe.io") } returns true
        every { managers.enabledGroups("mawe") } returns setOf("staff@mawe.io", "leads@mawe.io")
        every { directory.isMember("mawe", "staff@mawe.io", "ana@mawe.io") } returns true
        every { directory.isMember("mawe", "leads@mawe.io", "ana@mawe.io") } returns false
        every { store.isAdmin("mawe", "ana@mawe.io") } returns true
        every { managers.canSignIn("mawe", "ana@mawe.io") } returns true

        assertEquals(setOf(Role.ADMIN, Role.MANAGER), service.roles(user()))

        verify { managers.syncMember("mawe", Member("ana@mawe.io", "Ana"), setOf("staff@mawe.io")) }
        verify { store.saveCheck("mawe", "ana@mawe.io", true, now) }
    }

    @Test
    fun `later requests read the stored roles without the directory`() {
        every { store.checkedAt("mawe", "ana@mawe.io") } returns now.plusSeconds(1)
        every { store.isAdmin("mawe", "ana@mawe.io") } returns false
        every { managers.canSignIn("mawe", "ana@mawe.io") } returns true

        assertEquals(setOf(Role.MANAGER), service.roles(user()))

        verify(exactly = 0) { directory.isMember(any(), any(), any()) }
        verify(exactly = 0) { managers.syncMember(any(), any(), any()) }
    }

    @Test
    fun `federated users get no role from Cognito groups`() {
        every { store.checkedAt(any(), any()) } returns now

        assertEquals(emptySet(), service.roles(user(groups = listOf("ADMIN"))))
    }

    @Test
    fun `demo users of the configured directory and companies without a customer file keep their Cognito groups`() {
        every { store.checkedAt(any(), any()) } returns now
        every { directory.isMember(any(), any(), any()) } returns false

        assertEquals(setOf(Role.ADMIN), service.roles(user(company = "varanda", groups = listOf("ADMIN"))))
        assertEquals(setOf(Role.MANAGER), service.roles(user(company = "company-1", groups = listOf("manager"))))
    }

    @Test
    fun `a directory that cannot be read keeps the stored roles, and is asked again only after a minute`() {
        every { store.checkedAt("mawe", "ana@mawe.io") } returns now.minusSeconds(3600)
        every { directory.isMember(any(), any(), any()) } throws DirectoryUnavailableException("mawe", IllegalStateException())
        every { store.isAdmin("mawe", "ana@mawe.io") } returns true

        assertEquals(setOf(Role.ADMIN), service.roles(user()))
        clock.advance(Duration.ofSeconds(30))
        assertEquals(setOf(Role.ADMIN), service.roles(user()))
        verify(exactly = 1) { directory.isMember(any(), any(), any()) }

        clock.advance(Duration.ofSeconds(31))
        service.roles(user())
        verify(exactly = 2) { directory.isMember(any(), any(), any()) }
        verify(exactly = 0) { store.saveCheck(any(), any(), any(), any()) }
    }

    @Test
    fun `someone never checked cannot get roles while the directory is unavailable`() {
        every { store.checkedAt("mawe", "ana@mawe.io") } returns null
        every { directory.isMember(any(), any(), any()) } throws DirectoryUnavailableException("mawe", IllegalStateException())

        assertThrows<DirectoryUnavailableException> { service.roles(user()) }
        assertThrows<DirectoryUnavailableException> { service.roles(user()) }

        verify(exactly = 1) { directory.isMember(any(), any(), any()) }
    }

    @Test
    fun `a check that succeeds after a failure clears it`() {
        every { store.checkedAt("mawe", "ana@mawe.io") } returns now.minusSeconds(3600)
        every { directory.isMember(any(), any(), any()) } throws DirectoryUnavailableException("mawe", IllegalStateException()) andThen false andThen false
        service.roles(user())
        clock.advance(Duration.ofMinutes(2))

        service.roles(user(signedInAt = clock.instant()))
        service.roles(user(signedInAt = clock.instant()))

        verify(exactly = 3) { directory.isMember(any(), any(), any()) }
        verify(exactly = 2) { store.saveCheck("mawe", "ana@mawe.io", false, any()) }
    }

    @Test
    fun `the access sync keeps the stored admins when the directory fails`() {
        every { directory.members("mawe", "admin@mawe.io") } throws DirectoryUnavailableException("mawe", IllegalStateException())

        assertThrows<DirectoryUnavailableException> { service.sync("mawe") }

        verify(exactly = 0) { store.replaceAdmins(any(), any()) }
    }

    @Test
    fun `a person without a name in the token is stored under their email`() {
        every { store.checkedAt(any(), any()) } returns null
        every { directory.isMember(any(), any(), any()) } returns false

        service.roles(user().copy(name = null))

        verify { managers.syncMember("mawe", Member("ana@mawe.io", "ana@mawe.io"), emptySet()) }
        verify { store.saveCheck("mawe", "ana@mawe.io", false, now) }
    }

    @Test
    fun `the access sync covers every customer and every company with manager groups`() {
        every { managers.companiesWithManagerGroups() } returns listOf("mawe", "company-1")

        assertEquals(listOf("mawe", "varanda", "company-1"), service.companiesToSync())
    }

    @Test
    fun `the access sync re-reads managers and the admin groups' members`() {
        every { directory.members("mawe", "admin@mawe.io") } returns setOf(Member("Bia@mawe.io", "Bia"), Member("caio@mawe.io", "Caio"))

        service.sync("mawe")

        verify { managers.syncMembership("mawe") }
        verify { store.replaceAdmins("mawe", setOf("Bia@mawe.io", "caio@mawe.io")) }
    }

    @Test
    fun `a company without admin groups has no directory admins`() {
        service.sync("company-1")

        verify { store.replaceAdmins("company-1", emptySet()) }
    }
}
