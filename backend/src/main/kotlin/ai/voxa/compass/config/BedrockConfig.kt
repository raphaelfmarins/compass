package ai.voxa.compass.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.awscore.retry.AwsRetryStrategy
import software.amazon.awssdk.http.apache.ApacheHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.retries.api.BackoffStrategy
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClientBuilder
import java.time.Duration

/**
 * Bedrock calls of every model step (reading, answer, rule extraction, translation). Bedrock throttles (429
 * ThrottlingException) when the account's per-minute quota is used up; a call then tries again up to [maxAttempts]
 * times in all, waiting between half and all of [baseBackoff] × 2^(retry − 1), capped at [maxBackoff], and gives up
 * at [timeout], waits included. Other transient errors (5xx) are retried as the AWS SDK does by default.
 */
@ConfigurationProperties("compass.bedrock")
data class BedrockProperties(
    val region: String,
    val maxAttempts: Int = 6,
    val baseBackoff: Duration = Duration.ofSeconds(1),
    val maxBackoff: Duration = Duration.ofSeconds(16),
    val timeout: Duration = Duration.ofMinutes(2),
)

/**
 * The Bedrock client Spring AI's Bedrock Converse chat model uses (it takes a [BedrockRuntimeClient] bean when there
 * is one). Spring AI's own retry does not apply to Bedrock Converse, so retries are the AWS SDK's, configured here.
 */
@Configuration
class BedrockConfig {
    @Bean
    fun bedrockRuntimeClient(properties: BedrockProperties): BedrockRuntimeClient = bedrockRuntimeClient(properties, BedrockRuntimeClient.builder())
}

/** [builder] with the region, Spring AI's default HTTP timeouts and the throttling retries of [properties]. */
fun bedrockRuntimeClient(properties: BedrockProperties, builder: BedrockRuntimeClientBuilder): BedrockRuntimeClient {
    val retries = AwsRetryStrategy.standardRetryStrategy().toBuilder()
        .maxAttempts(properties.maxAttempts)
        .throttlingBackoffStrategy(throttlingBackoff(properties))
        .build()
    return builder.region(Region.of(properties.region))
        .httpClientBuilder(ApacheHttpClient.builder().connectionTimeout(CONNECTION_TIMEOUT).socketTimeout(SOCKET_TIMEOUT))
        .overrideConfiguration { it.retryStrategy(retries).apiCallTimeout(properties.timeout) }
        .build()
}

internal fun throttlingBackoff(properties: BedrockProperties): BackoffStrategy =
    BackoffStrategy.exponentialDelayHalfJitter(properties.baseBackoff, properties.maxBackoff)

private val CONNECTION_TIMEOUT = Duration.ofSeconds(5)
private val SOCKET_TIMEOUT = Duration.ofSeconds(90)
