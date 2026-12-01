package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.DirectorySettings
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.service.DirectoryGroup
import ai.voxa.compass.service.DirectoryGroups
import com.fasterxml.jackson.annotation.JsonProperty
import com.google.auth.oauth2.GoogleCredentials
import com.google.auth.oauth2.ServiceAccountCredentials
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.util.UriBuilder
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration

/**
 * One customer's Google Workspace groups through the Admin SDK Directory API, read-only. The customer's service
 * account ([serviceAccountKey], JSON) acts as their Workspace admin ([DirectorySettings.adminSubject]) through
 * domain-wide delegation. Created per company by [CompanyDirectories].
 */
class GoogleDirectoryGroups(
    private val settings: DirectorySettings,
    serviceAccountKey: String,
    private val apiUrl: String,
    private val json: JsonMapper,
) : DirectoryGroups {
    private val credentials: GoogleCredentials = ServiceAccountCredentials
        .fromStream(serviceAccountKey.byteInputStream())
        .createScoped(SCOPES)
        .createDelegated(settings.adminSubject)
    /** Bounded calls: a stalled directory fails the request instead of holding it (and the sign-in) open. */
    private val log = LoggerFactory.getLogger(javaClass)

    private val rest = RestClient.builder()
        .baseUrl(apiUrl)
        .requestFactory(
            JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()).apply { setReadTimeout(READ_TIMEOUT) },
        )
        .build()

    override fun search(companyId: String, query: String?): List<DirectoryGroup> =
        pages(GroupsPage::class.java, { it.path("/admin/directory/v1/groups").queryParam("customer", settings.customer) })
            .filter { query.isNullOrBlank() || it.email.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) }
            .map { DirectoryGroup(it.email, it.name, it.directMembersCount.toInt()) }

    /** People in the group, including nested groups. The member resource has no name, so the email stands in for it. */
    override fun members(companyId: String, groupEmail: String): Set<Member> =
        pages(MembersPage::class.java, {
            it.path("/admin/directory/v1/groups/{group}/members").queryParam("includeDerivedMembership", true)
        }, groupEmail)
            .filter { it.type == USER && it.email != null }
            .map { Member(it.email!!, it.email) }
            .toSet()

    /**
     * `hasMember` also follows nested groups. Google rejects a group that does not exist (404) or a member outside the
     * group's domain (400): that person is not a member, and one bad group must not block everyone's sign-in, so it
     * counts as no membership and is logged (group email and status only) for the customer's setup to be fixed.
     */
    override fun isMember(companyId: String, groupEmail: String, email: String): Boolean {
        val body = try {
            rest.get()
                .uri("/admin/directory/v1/groups/{group}/hasMember/{member}", groupEmail, email.trim())
                .headers(::authorize)
                .retrieve()
                .body(String::class.java)
        } catch (e: HttpClientErrorException) {
            if (e.statusCode.value() !in REJECTED) throw e
            log.warn("event=directory_membership_rejected company={} group={} status={}", companyId, groupEmail, e.statusCode.value())
            return false
        }
        return json.readValue(body, HasMember::class.java).isMember
    }

    /** Follows `nextPageToken` until every page is read. */
    private fun <T> pages(type: Class<out Page<T>>, uri: (UriBuilder) -> UriBuilder, vararg variables: Any): List<T> {
        val all = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val body = rest.get()
                .uri { builder ->
                    uri(builder).queryParam("maxResults", PAGE_SIZE)
                        .apply { pageToken?.let { queryParam("pageToken", it) } }
                        .build(*variables)
                }
                .headers(::authorize)
                .retrieve()
                .body(String::class.java)
            val page = json.readValue(body, type)
            all += page.items
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return all
    }

    private fun authorize(headers: HttpHeaders) =
        credentials.getRequestMetadata(URI.create(apiUrl)).forEach { (name, values) -> headers.addAll(name, values) }

    interface Page<T> {
        val items: List<T>
        val nextPageToken: String?
    }

    data class GroupsPage(val groups: List<Group> = emptyList(), override val nextPageToken: String? = null) : Page<Group> {
        override val items get() = groups
    }

    data class Group(val email: String, val name: String, val directMembersCount: Long = 0)

    data class MembersPage(val members: List<GroupMember> = emptyList(), override val nextPageToken: String? = null) :
        Page<GroupMember> {
        override val items get() = members
    }

    data class GroupMember(val email: String? = null, val type: String? = null)

    data class HasMember(@JsonProperty("isMember") val isMember: Boolean = false)

    private companion object {
        const val USER = "USER"
        const val PAGE_SIZE = 200
        val REJECTED = setOf(400, 404)
        val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(5)
        val READ_TIMEOUT: Duration = Duration.ofSeconds(10)
        val SCOPES = listOf(
            "https://www.googleapis.com/auth/admin.directory.group.readonly",
            "https://www.googleapis.com/auth/admin.directory.group.member.readonly",
        )
    }
}
