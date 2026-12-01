package ai.voxa.compass.repository

import ai.voxa.compass.service.InvalidDirectorySecretException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DirectorySecretTest {
    private val json = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()
    private val key = """{"type": "service_account", "client_email": "sa@compass-test.iam.gserviceaccount.com", "private_key": "pem"}"""

    private fun parse(secret: String, fileAdminSubject: String = "") = DirectorySecret.parse(secret, fileAdminSubject, json)

    @Test
    fun `reads the admin subject and the service-account key from the secret`() {
        val secret = parse("""{"adminSubject": "workspace-admin@mawe.io", "serviceAccountKey": $key}""", fileAdminSubject = "file-admin@mawe.io")

        assertEquals("workspace-admin@mawe.io", secret.adminSubject)
        assertEquals(json.readTree(key), json.readTree(secret.serviceAccountKey))
    }

    @Test
    fun `a secret without an admin subject takes the customer file's`() {
        assertEquals("file-admin@mawe.io", parse("""{"serviceAccountKey": $key}""", "file-admin@mawe.io").adminSubject)
        assertEquals("file-admin@mawe.io", parse("""{"adminSubject": null, "serviceAccountKey": $key}""", "file-admin@mawe.io").adminSubject)
    }

    @Test
    fun `the admin subject is trimmed`() {
        assertEquals("workspace-admin@mawe.io", parse("""{"adminSubject": " workspace-admin@mawe.io ", "serviceAccountKey": $key}""").adminSubject)
    }

    @Test
    fun `a plain service-account key is still accepted, with the customer file's admin subject`() {
        val secret = parse(key, fileAdminSubject = "file-admin@mawe.io")

        assertEquals("file-admin@mawe.io", secret.adminSubject)
        assertEquals(key, secret.serviceAccountKey)
    }

    @Test
    fun `a plain service-account key with its own admin subject uses it`() {
        val secret = parse(key.replace("{", "{\"adminSubject\": \"workspace-admin@mawe.io\", "))

        assertEquals("workspace-admin@mawe.io", secret.adminSubject)
    }

    @Test
    fun `no admin subject in the secret nor in the customer file is rejected`() {
        assertThrows<InvalidDirectorySecretException> { parse("""{"serviceAccountKey": $key}""") }
        assertThrows<InvalidDirectorySecretException> { parse(key) }
        assertThrows<InvalidDirectorySecretException> { parse("""{"adminSubject": " ", "serviceAccountKey": $key}""") }
    }

    @Test
    fun `an admin subject in the secret that is not an email is rejected, even with one in the customer file`() {
        val error = assertThrows<InvalidDirectorySecretException> {
            parse("""{"adminSubject": "admins", "serviceAccountKey": $key}""", "file-admin@mawe.io")
        }
        assertEquals("The directory secret has an adminSubject that is not an email", error.message)
        assertThrows<InvalidDirectorySecretException> {
            parse("""{"adminSubject": {"email": "workspace-admin@mawe.io"}, "serviceAccountKey": $key}""", "file-admin@mawe.io")
        }
    }

    @Test
    fun `a secret that is empty, not JSON, or without a service-account key object is rejected`() {
        listOf(
            "",
            "not json",
            """{"adminSubject": "workspace-admin@mawe.io"}""",
            """{"adminSubject": "workspace-admin@mawe.io", "serviceAccountKey": "a string"}""",
            """{"adminSubject": "workspace-admin@mawe.io", "serviceAccountKey": {"type": "authorized_user"}}""",
            """{"adminSubject": "workspace-admin@mawe.io", "serviceAccountKey": {"type": ["service_account"]}}""",
            "[]",
        ).forEach { secret -> assertThrows<InvalidDirectorySecretException>(secret) { parse(secret, "file-admin@mawe.io") } }
    }

    @Test
    fun `the rejection never reveals the secret's content`() {
        val secret = """{"adminSubject": "workspace-admin@mawe.io", "serviceAccountKey": "private-key-material"}"""

        val error = assertThrows<InvalidDirectorySecretException> { parse(secret) }

        assertFalse(error.message.orEmpty().contains("private-key-material"))
        assertFalse(error.message.orEmpty().contains("workspace-admin"))
        assertEquals(null, error.cause)
    }
}
