package ai.voxa.compass.config

import ai.voxa.compass.IntegrationTest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
import java.time.Duration
import kotlin.test.assertEquals

class BedrockClientWiringTest : IntegrationTest() {
    @Autowired
    private lateinit var client: BedrockRuntimeClient

    @Test
    fun `the app's Bedrock client retries throttled calls within the configured bounds`() {
        val configuration = client.serviceClientConfiguration()
        val overrides = configuration.overrideConfiguration()

        assertEquals(Region.US_EAST_1, configuration.region())
        assertEquals(6, overrides.retryStrategy().get().maxAttempts())
        assertEquals(Duration.ofMinutes(5), overrides.apiCallTimeout().get())
    }
}
