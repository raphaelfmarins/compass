package ai.voxa.compass.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import java.net.URI
import java.time.Clock

@Configuration
class StorageConfig(private val properties: StorageProperties) {
    private val credentials: AwsCredentialsProvider
        get() = if (properties.accessKeyId.isNullOrBlank()) {
            DefaultCredentialsProvider.create()
        } else {
            StaticCredentialsProvider.create(AwsBasicCredentials.create(properties.accessKeyId, properties.secretAccessKey))
        }

    // Path-style addressing keeps S3-compatible local storage working; AWS S3 accepts it too.
    private val s3Configuration = S3Configuration.builder().pathStyleAccessEnabled(true).build()

    @Bean
    fun s3Client(): S3Client = S3Client.builder()
        .region(Region.of(properties.region))
        .credentialsProvider(credentials)
        .serviceConfiguration(s3Configuration)
        .apply { properties.endpoint?.takeIf { it.isNotBlank() }?.let { endpointOverride(URI.create(it)) } }
        .build()

    @Bean
    fun s3Presigner(): S3Presigner = S3Presigner.builder()
        .region(Region.of(properties.region))
        .credentialsProvider(credentials)
        .serviceConfiguration(s3Configuration)
        .apply { properties.endpoint?.takeIf { it.isNotBlank() }?.let { endpointOverride(URI.create(it)) } }
        .build()
}

@Configuration
class ClockConfig {
    @Bean
    fun clock(): Clock = Clock.systemUTC()
}
