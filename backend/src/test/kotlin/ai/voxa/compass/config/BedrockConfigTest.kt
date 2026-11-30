package ai.voxa.compass.config

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.ai.bedrock.converse.BedrockChatOptions
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel
import org.springframework.ai.chat.prompt.Prompt
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.exception.ApiCallTimeoutException
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
import software.amazon.awssdk.services.bedrockruntime.model.ThrottlingException
import software.amazon.awssdk.services.bedrockruntime.model.ValidationException
import java.net.URI
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BedrockConfigTest {
    private val fast = BedrockProperties(
        region = "us-east-1",
        maxAttempts = 4,
        baseBackoff = Duration.ofMillis(10),
        maxBackoff = Duration.ofMillis(40),
        timeout = Duration.ofSeconds(10),
    )

    @Test
    fun `a throttled model call waits and is retried until Bedrock answers`() {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(error(429, "ThrottlingException")) }
            server.enqueue(answer("ok"))
            server.start()

            val chatModel = BedrockProxyChatModel.builder().region(Region.US_EAST_1).bedrockRuntimeClient(client(server, fast)).build()
            val response = chatModel.call(Prompt("hello", BedrockChatOptions.builder().model("model").build()))

            assertEquals("ok", response.result?.output?.text)
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun `a call still throttled after the last attempt fails with the throttling error`() {
        MockWebServer().use { server ->
            repeat(fast.maxAttempts) { server.enqueue(error(429, "ThrottlingException")) }
            server.start()

            assertThrows<ThrottlingException> { converse(client(server, fast)) }
            assertEquals(fast.maxAttempts, server.requestCount)
        }
    }

    @Test
    fun `retries stop at the call's total time, waits included`() {
        MockWebServer().use { server ->
            repeat(5) { server.enqueue(error(429, "ThrottlingException")) }
            server.start()
            val slow = fast.copy(maxAttempts = 5, baseBackoff = Duration.ofSeconds(2), maxBackoff = Duration.ofSeconds(2), timeout = Duration.ofMillis(500))

            val started = System.nanoTime()
            assertThrows<ApiCallTimeoutException> { converse(client(server, slow)) }

            assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(2), "gave up at the total time")
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `a request Bedrock rejects is not retried`() {
        MockWebServer().use { server ->
            server.enqueue(error(400, "ValidationException"))
            server.start()

            assertThrows<ValidationException> { converse(client(server, fast)) }
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `throttled retries wait between half and all of the exponential delay, capped`() {
        val strategy = throttlingBackoff(fast)

        repeat(20) {
            assertTrue(strategy.computeDelay(2) in Duration.ofMillis(5)..Duration.ofMillis(10))
            assertTrue(strategy.computeDelay(3) in Duration.ofMillis(10)..Duration.ofMillis(20))
            assertTrue(strategy.computeDelay(6) in Duration.ofMillis(20)..Duration.ofMillis(40))
        }
    }

    private fun client(server: MockWebServer, properties: BedrockProperties): BedrockRuntimeClient = bedrockRuntimeClient(
        properties,
        BedrockRuntimeClient.builder()
            .endpointOverride(URI(server.url("/").toString()))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))),
    )

    private fun converse(client: BedrockRuntimeClient) = client.converse { request ->
        request.modelId("model").messages({ it.role("user").content({ content -> content.text("hello") }) })
    }

    private fun error(status: Int, type: String) = MockResponse.Builder().code(status)
        .addHeader("Content-Type", "application/json")
        .addHeader("x-amzn-ErrorType", type)
        .body("""{"message":"$type"}""")
        .build()

    private fun answer(text: String) = MockResponse.Builder()
        .addHeader("Content-Type", "application/json")
        .body(
            """
            {"output":{"message":{"role":"assistant","content":[{"text":"$text"}]}},"stopReason":"end_turn",
             "usage":{"inputTokens":1,"outputTokens":1,"totalTokens":2},"metrics":{"latencyMs":1}}
            """.trimIndent(),
        )
        .build()
}
