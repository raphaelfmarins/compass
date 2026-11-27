package ai.voxa.compass.repository

import ai.voxa.compass.config.DirectoryProperties
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.service.DirectoryGroup
import ai.voxa.compass.service.DirectoryGroups
import com.google.auth.oauth2.GoogleCredentials
import com.google.auth.oauth2.ServiceAccountCredentials
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.util.UriBuilder
import tools.jackson.databind.json.JsonMapper
import java.net.URI

/**
 * Google Workspace groups through the Admin SDK Directory API, read-only. A service account with domain-wide
 * delegation acts as a Workspace admin. Every company is served by the configured Workspace for now.
 */
@Component
@ConditionalOnProperty("compass.directory.provider", havingValue = "google")
class GoogleDirectoryGroups(properties: DirectoryProperties, private val json: JsonMapper) : DirectoryGroups {
    private val google = properties.google
    private val credentials: GoogleCredentials = ServiceAccountCredentials
        .fromStream(google.credentials.byteInputStream())
        .createScoped(SCOPES)
        .createDelegated(google.adminSubject)
    private val rest = RestClient.builder().baseUrl(google.apiUrl).build()

    override fun search(companyId: String, query: String?): List<DirectoryGroup> =
        pages(GroupsPage::class.java, { it.path("/admin/directory/v1/groups").queryParam("customer", google.customer) })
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
                .headers { headers -> authorization().forEach { (name, values) -> headers.addAll(name, values) } }
                .retrieve()
                .body(String::class.java)
            val page = json.readValue(body, type)
            all += page.items
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return all
    }

    private fun authorization(): Map<String, List<String>> = credentials.getRequestMetadata(URI.create(google.apiUrl))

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

    private companion object {
        const val USER = "USER"
        const val PAGE_SIZE = 200
        val SCOPES = listOf(
            "https://www.googleapis.com/auth/admin.directory.group.readonly",
            "https://www.googleapis.com/auth/admin.directory.group.member.readonly",
        )
    }
}
