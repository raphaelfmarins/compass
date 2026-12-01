package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.service.DirectoryGroup
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.web.client.HttpServerErrorException
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GoogleDirectoryGroupsTest {
    private val server = MockWebServer().apply { start() }
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val json = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()

    private val directory = GoogleDirectoryGroups(
        "my_customer",
        DirectorySecret.parse(directorySecret("admin@varanda.example", tokenUri = server.url("/token").toString()), "", json),
        server.url("/").toString().removeSuffix("/"),
        json,
    )

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val url = request.url
                val path = url.encodedPath.replace("%40", "@")
                val body = when {
                    path == "/token" -> """{"access_token": "directory-token", "expires_in": 3600, "token_type": "Bearer"}"""
                    path == "/admin/directory/v1/groups" && url.queryParameter("pageToken") == null -> """
                        {"groups": [
                          {"email": "store-managers@varanda.example", "name": "Store managers", "directMembersCount": "3"},
                          {"email": "hr-team@varanda.example", "name": "HR team", "directMembersCount": "1"}
                        ], "nextPageToken": "page-2"}
                    """
                    path == "/admin/directory/v1/groups" -> """
                        {"groups": [{"email": "regional-directors@varanda.example", "name": "Regional directors", "directMembersCount": "2"}]}
                    """
                    path == "/admin/directory/v1/groups/store-managers@varanda.example/members" -> """
                        {"members": [
                          {"email": "ana.ribeiro@varanda.example", "type": "USER", "status": "ACTIVE"},
                          {"email": "regional-directors@varanda.example", "type": "GROUP"},
                          {"email": "julien.moreau@varanda.example", "type": "USER", "status": "ACTIVE"},
                          {"type": "CUSTOMER"}
                        ]}
                    """
                    path == "/admin/directory/v1/groups/admin@varanda.example/hasMember/helena@varanda.example" -> """{"isMember": true}"""
                    path == "/admin/directory/v1/groups/admin@varanda.example/hasMember/ana@varanda.example" -> """{"isMember": false}"""
                    path.startsWith("/admin/directory/v1/groups/broken@varanda.example/") -> return MockResponse.Builder().code(500).body("{}").build()
                    else -> return MockResponse.Builder().code(404).body("{}").build()
                }
                return MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()
            }
        }
    }

    @AfterEach
    fun stop() = server.close()

    @Test
    fun `lists every page of the customer's groups with an access token for the delegated admin`() {
        val groups = directory.search("company-1", null)

        assertEquals(
            listOf(
                DirectoryGroup("store-managers@varanda.example", "Store managers", 3),
                DirectoryGroup("hr-team@varanda.example", "HR team", 1),
                DirectoryGroup("regional-directors@varanda.example", "Regional directors", 2),
            ),
            groups,
        )
        val tokenRequest = requests.first { it.url.encodedPath == "/token" }.body!!.utf8()
        assertTrue(tokenRequest.contains("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer"))
        assertTrue(assertion(tokenRequest).contains("\"sub\":\"admin@varanda.example\""))
        assertTrue(assertion(tokenRequest).contains("admin.directory.group.readonly"))
        assertTrue(assertion(tokenRequest).contains("admin.directory.group.member.readonly"))
        val listRequest = requests.first { it.url.encodedPath == "/admin/directory/v1/groups" }
        assertEquals("Bearer directory-token", listRequest.headers["Authorization"])
        assertEquals("my_customer", listRequest.url.queryParameter("customer"))
    }

    @Test
    fun `filters groups by email or name`() {
        assertEquals(listOf("Regional directors"), directory.search("company-1", "REGIONAL").map { it.name })
        assertEquals(listOf("hr-team@varanda.example"), directory.search("company-1", "hr team").map { it.email })
    }

    @Test
    fun `members are the people in the group, nested groups included`() {
        val members = directory.members("company-1", "store-managers@varanda.example")

        assertEquals(
            setOf(
                Member("ana.ribeiro@varanda.example", "ana.ribeiro@varanda.example"),
                Member("julien.moreau@varanda.example", "julien.moreau@varanda.example"),
            ),
            members,
        )
        val request = requests.first { it.url.encodedPath.endsWith("/members") }
        assertEquals("true", request.url.queryParameter("includeDerivedMembership"))
    }

    @Test
    fun `asks the directory whether a person is in a group`() {
        assertTrue(directory.isMember("company-1", "admin@varanda.example", " helena@varanda.example "))
        assertFalse(directory.isMember("company-1", "admin@varanda.example", "ana@varanda.example"))
        assertEquals("Bearer directory-token", requests.first { it.url.encodedPath.contains("/hasMember/") }.headers["Authorization"])
    }

    @Test
    fun `a group Google rejects means no membership, but a directory failure fails the call`() {
        assertFalse(directory.isMember("company-1", "unknown@varanda.example", "ana@varanda.example"))
        assertThrows<HttpServerErrorException> { directory.isMember("company-1", "broken@varanda.example", "ana@varanda.example") }
    }

    @Test
    fun `a plain service-account key with a top-level admin subject delegates to that admin`() {
        val plainKey = serviceAccountKey(tokenUri = server.url("/token").toString())
            .replaceFirst("{", "{\"adminSubject\": \"legacy-admin@varanda.example\", ")
        val legacy = GoogleDirectoryGroups("my_customer", DirectorySecret.parse(plainKey, "", json), server.url("/").toString().removeSuffix("/"), json)

        legacy.search("company-1", null)

        val tokenRequest = requests.first { it.url.encodedPath == "/token" }.body!!.utf8()
        assertTrue(assertion(tokenRequest).contains("\"sub\":\"legacy-admin@varanda.example\""))
    }

    private fun assertion(tokenRequest: String): String {
        val jwt = tokenRequest.substringAfter("assertion=").substringBefore('&')
        return String(Base64.getUrlDecoder().decode(jwt.split('.')[1]))
    }
}

/** A throwaway service-account key whose tokens come from [tokenUri] (unreachable by default). */
fun directorySecret(adminSubject: String, tokenUri: String = "http://127.0.0.1:1/token") =
    """{"adminSubject": "$adminSubject", "serviceAccountKey": ${serviceAccountKey(tokenUri)}}"""

fun serviceAccountKey(tokenUri: String = "http://127.0.0.1:1/token"): String {
    val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private
    val pem = "-----BEGIN PRIVATE KEY-----\n${Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(key.encoded)}\n-----END PRIVATE KEY-----\n"
        .replace("\n", "\\n")
    return """
        {
          "type": "service_account",
          "project_id": "compass-test",
          "private_key_id": "key-1",
          "private_key": "$pem",
          "client_email": "compass-directory@compass-test.iam.gserviceaccount.com",
          "client_id": "1",
          "token_uri": "$tokenUri"
        }
    """.trimIndent()
}
