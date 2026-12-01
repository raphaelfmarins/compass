package ai.voxa.compass.repository

import ai.voxa.compass.config.DirectoryProperties
import ai.voxa.compass.domain.access.DirectoryProvider
import ai.voxa.compass.service.DirectoryCredentials
import ai.voxa.compass.service.DirectoryUnavailableException
import ai.voxa.compass.service.InvalidDirectorySecretException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomerDirectoriesTest {
    private val json = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()

    @Nested
    inner class CustomerFiles {
        private val customers = ClasspathCustomers(json)

        @Test
        fun `loads every customer file of the repository`() {
            val mawe = customers.find("mawe")!!

            assertEquals(listOf("mawe.io"), mawe.emailDomains)
            assertEquals(listOf("admin@mawe.io"), mawe.adminGroups)
            assertEquals(DirectoryProvider.GOOGLE, mawe.directory.provider)
            assertEquals("compass/directory/mawe", mawe.directory.credentialsSecret)
            assertEquals("", mawe.directory.adminSubject, "the admin subject lives in the directory secret")
            assertEquals(DirectoryProvider.CONFIGURED, customers.find("varanda")!!.directory.provider)
            assertEquals(setOf("mawe", "varanda"), customers.all().map { it.id }.toSet())
        }

        @Test
        fun `an unknown company has no customer`() {
            assertNull(customers.find("acme"))
        }

        @Test
        fun `a file not named after its id, an unknown key, an empty file or no file at all fail the startup`() {
            listOf("misnamed", "unknown-key", "empty", "none").forEach { folder ->
                assertThrows<IllegalStateException>(folder) { ClasspathCustomers(json, "classpath*:customer-files/$folder/*.yml") }
            }
        }
    }

    @Nested
    inner class Routing {
        private val properties = DirectoryProperties(
            groups = listOf(
                DirectoryProperties.Group(
                    "hr-team@varanda.example",
                    "HR team",
                    listOf(DirectoryProperties.Member("helena.costa@varanda.example", "Helena Costa")),
                ),
            ),
            googleApiUrl = "http://127.0.0.1:1",
        )
        private val credentials = mockk<DirectoryCredentials>()
        private val directories = CompanyDirectories(ClasspathCustomers(json), credentials, properties, json)

        @Test
        fun `configured customers and companies without a customer file use the demo groups`() {
            assertTrue(directories.isMember("varanda", "HR-team@varanda.example", " Helena.Costa@varanda.example"))
            assertFalse(directories.isMember("company-1", "hr-team@varanda.example", "ana@varanda.example"))
            assertEquals(1, directories.search("company-1", "hr").single().memberCount)
            assertEquals(setOf("helena.costa@varanda.example"), directories.members("varanda", "hr-team@varanda.example").map { it.email }.toSet())
            verify(exactly = 0) { credentials.secret(any()) }
        }

        @Test
        fun `a Google customer whose key cannot be read is unavailable and asked again next time`() {
            every { credentials.secret("compass/directory/mawe") } throws IllegalStateException("no secret value")

            assertThrows<DirectoryUnavailableException> { directories.search("mawe", null) }
            assertThrows<DirectoryUnavailableException> { directories.isMember("mawe", "admin@mawe.io", "ana@mawe.io") }

            verify(exactly = 2) { credentials.secret("compass/directory/mawe") }
        }

        @Test
        fun `a Google customer whose secret has no admin subject is unavailable, naming only the problem`() {
            every { credentials.secret("compass/directory/mawe") } returns serviceAccountKey()

            val error = assertThrows<DirectoryUnavailableException> { directories.search("mawe", null) }

            assertEquals("mawe", error.companyId)
            assertIs<InvalidDirectorySecretException>(error.cause)
            assertEquals("The directory secret has no adminSubject, nor has the customer file", error.secretProblem)
        }

        @Test
        fun `a customer file's admin subject still pairs with a plain service-account key`() {
            val legacy = CompanyDirectories(ClasspathCustomers(json, "classpath*:customer-files/legacy/*.yml"), credentials, properties, json)
            every { credentials.secret("compass/directory/acme") } returns serviceAccountKey()

            val error = assertThrows<DirectoryUnavailableException> { legacy.search("acme", null) }

            assertNull(error.secretProblem, "the secret is accepted; only the unreachable Google API fails")
        }

        @Test
        fun `a Google directory that does not answer is unavailable, with the key read once`() {
            every { credentials.secret("compass/directory/mawe") } returns directorySecret("workspace-admin@mawe.io")

            assertThrows<DirectoryUnavailableException> { directories.members("mawe", "admin@mawe.io") }
            assertThrows<DirectoryUnavailableException> { directories.members("mawe", "admin@mawe.io") }

            verify(exactly = 1) { credentials.secret("compass/directory/mawe") }
        }
    }
}
