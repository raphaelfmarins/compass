package ai.voxa.compass.config

import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.awscore.retry.AwsRetryStrategy
import software.amazon.awssdk.core.interceptor.Context
import software.amazon.awssdk.core.interceptor.ExecutionAttributes
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor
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
 * at [timeout], waits included (Spring AI's default: rule extraction can take minutes). Other transient errors (5xx)
 * are retried as the AWS SDK does by default. The SDK's retry circuit breaker stays on, so sustained throttling stops
 * retrying instead of adding load; each throttled attempt is logged (status only) by [ThrottleLog].
 */
@ConfigurationProperties("compass.bedrock")
data class BedrockProperties(
    val region: String,
    val maxAttempts: Int = 6,
    val baseBackoff: Duration = Duration.ofSeconds(1),
    val maxBackoff: Duration = Duration.ofSeconds(16),
    val timeout: Duration = Duration.ofMinutes(5),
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
        .overrideConfiguration { it.retryStrategy(retries).apiCallTimeout(properties.timeout).addExecutionInterceptor(ThrottleLog) }
        .build()
}

internal fun throttlingBackoff(properties: BedrockProperties): BackoffStrategy =
    BackoffStrategy.exponentialDelayHalfJitter(properties.baseBackoff, properties.maxBackoff)

private val CONNECTION_TIMEOUT = Duration.ofSeconds(5)
private val SOCKET_TIMEOUT = Duration.ofSeconds(90)

/** Logs every throttled Bedrock attempt (status and operation only), so quota pressure shows even when a retry succeeds. */
internal object ThrottleLog : ExecutionInterceptor {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun afterTransmission(context: Context.AfterTransmission, attributes: ExecutionAttributes) {
        val status = context.httpResponse().statusCode()
        if (status == THROTTLED) log.warn("bedrock_throttled status={} operation={}", status, context.request().javaClass.simpleName)
    }

    private const val THROTTLED = 429
}
