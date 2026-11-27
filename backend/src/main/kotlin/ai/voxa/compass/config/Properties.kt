package ai.voxa.compass.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("compass.storage")
data class StorageProperties(
    val bucket: String,
    val region: String,
    /** Set only for S3-compatible local storage; AWS S3 is used when empty. */
    val endpoint: String? = null,
    /** Static keys for local storage; the AWS default credentials chain is used when empty. */
    val accessKeyId: String? = null,
    val secretAccessKey: String? = null,
    val downloadUrlTtl: Duration = Duration.ofMinutes(5),
)

@ConfigurationProperties("compass.security")
data class SecurityProperties(
    val companyClaim: String,
    val rolesClaim: String,
    val nameClaim: String,
)

@ConfigurationProperties("compass.directory")
data class DirectoryProperties(val groups: List<Group> = emptyList()) {
    data class Group(val email: String, val name: String, val members: List<Member> = emptyList())

    data class Member(val email: String, val name: String)
}
