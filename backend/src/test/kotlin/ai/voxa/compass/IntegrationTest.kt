package ai.voxa.compass

import ai.voxa.compass.service.PolicyFileProcessing
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder
import org.testcontainers.containers.GenericContainer
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import java.net.URI
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

const val ISSUER = "https://auth.compass.test"

@SpringBootTest(
    properties = [
        "JWT_ISSUER_URI=$ISSUER",
        "JWT_JWK_SET_URI=$ISSUER/.well-known/jwks.json",
    ],
)
@AutoConfigureMockMvc
@Import(IntegrationTest.TestBeans::class)
abstract class IntegrationTest {
    @Autowired
    protected lateinit var mvc: MockMvc

    @Autowired
    protected lateinit var processing: RecordingProcessing

    @Autowired
    protected lateinit var models: FakeModels

    @Autowired
    protected lateinit var embeddings: FakeEmbeddings

    @BeforeEach
    fun resetModels() {
        models.reset()
        embeddings.available = true
    }

    /** Each test works in its own company, so tests never see each other's data. */
    protected val companyId = "company-${UUID.randomUUID()}"

    protected fun <B : AbstractMockHttpServletRequestBuilder<B>> B.asAdmin(company: String = companyId): B =
        header("Authorization", "Bearer ${token(company, listOf("admin"))}")

    protected fun <B : AbstractMockHttpServletRequestBuilder<B>> B.asManager(email: String? = null, company: String = companyId): B =
        header("Authorization", "Bearer ${token(company, listOf("manager"), email)}")

    protected fun token(company: String?, roles: List<String>, email: String? = null): String {
        val claims = JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject("user-1")
            .expirationTime(Date.from(Instant.now().plusSeconds(300)))
            .claim("cognito:groups", roles)
            .claim("name", "Helena Costa")
            .apply { company?.let { claim("custom:company_id", it) } }
            .apply { email?.let { claim("email", it) } }
            .build()
        return SignedJWT(JWSHeader(JWSAlgorithm.RS256), claims).apply { sign(RSASSASigner(KEYS.private as RSAPrivateKey)) }.serialize()
    }

    class RecordingProcessing : PolicyFileProcessing {
        val started = CopyOnWriteArrayList<UUID>()

        override fun start(companyId: String, fileId: UUID) {
            started.add(fileId)
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    class TestBeans {
        @Bean
        @ServiceConnection
        fun postgres(): PostgreSQLContainer = POSTGRES

        @Bean
        fun jwtDecoder(): JwtDecoder = NimbusJwtDecoder.withPublicKey(KEYS.public as RSAPublicKey).build()

        @Bean
        @Primary
        fun recordingProcessing() = RecordingProcessing()

        /** Stands in for the reader, composer and translator models. */
        @Bean
        @Primary
        fun fakeModels() = FakeModels()

        @Bean
        @Primary
        fun fakeEmbeddings() = FakeEmbeddings()
    }

    companion object {
        const val BUCKET = "compass-policy-files"
        private const val S3_KEY = "compass"
        private const val S3_SECRET = "compass-test-secret"

        private val KEYS = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

        private val POSTGRES = PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg18").asCompatibleSubstituteFor("postgres"),
        )

        private val S3 = GenericContainer(DockerImageName.parse("chrislusf/seaweedfs:4.55"))
            .withCommand("server", "-dir=/data", "-s3", "-s3.port=8333")
            .withEnv("AWS_ACCESS_KEY_ID", S3_KEY)
            .withEnv("AWS_SECRET_ACCESS_KEY", S3_SECRET)
            .withExposedPorts(8333)
            .waitingFor(Wait.forHttp("/healthz").forPort(8333))

        val s3Endpoint: String by lazy { "http://${S3.host}:${S3.getMappedPort(8333)}" }

        init {
            S3.start()
            S3Client.builder()
                .endpointOverride(URI.create(s3Endpoint))
                .region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(S3_KEY, S3_SECRET)))
                .build()
                .use { it.createBucket { request -> request.bucket(BUCKET) } }
        }

        @JvmStatic
        @DynamicPropertySource
        fun storage(registry: DynamicPropertyRegistry) {
            registry.add("compass.storage.endpoint") { s3Endpoint }
            registry.add("compass.storage.access-key-id") { S3_KEY }
            registry.add("compass.storage.secret-access-key") { S3_SECRET }
        }
    }
}
