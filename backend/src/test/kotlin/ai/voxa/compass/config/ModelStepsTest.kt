package ai.voxa.compass.config

import ai.voxa.compass.repository.PromptVersion
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.ai.anthropic.AnthropicChatModel
import org.springframework.ai.chat.model.ChatModel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ModelStepsTest {
    private val bedrock = mockk<ChatModel>()
    private val anthropic = mockk<ChatModel>()
    private val prompt = PromptVersion("answer", 2, "us.anthropic.claude-haiku-4-5", 2500, "system", "user", temperature = 0.0)

    private fun steps(flags: Map<String, String> = emptyMap(), onAnthropic: () -> Unit = {}) =
        ModelSteps(staticFlags("model-steps-test", flags), bedrock) { onAnthropic(); anthropic }

    @Test
    fun `bedrock with the prompt unchanged when no flag is set`() {
        var built = false
        val step = steps(onAnthropic = { built = true }).resolve(ModelSteps.ANSWER, prompt, "claude-sonnet-5")

        assertSame(bedrock, step.chatModel)
        assertEquals(prompt, step.prompt)
        assertFalse(built, "the Anthropic model is only built for a step that uses it")
    }

    @Test
    fun `anthropic with its own model id and no temperature, which that API rejects`() {
        val step = steps(mapOf(ModelSteps.ANSWER to "anthropic")).resolve(ModelSteps.ANSWER, prompt, "claude-sonnet-5")

        assertSame(anthropic, step.chatModel)
        assertEquals("claude-sonnet-5", step.prompt.model)
        assertNull(step.prompt.temperature)
        assertEquals(prompt.system, step.prompt.system)
        assertFalse(step.prompt.structuredOutput, "the answer schema is too complex for structured outputs")
    }

    @Test
    fun `reading and rule extraction on anthropic use structured outputs`() {
        val steps = steps(mapOf(ModelSteps.READING to "anthropic", ModelSteps.RULE_EXTRACTION to "anthropic"))

        assertTrue(steps.resolve(ModelSteps.READING, prompt, "claude-haiku-5-5").prompt.structuredOutput)
        assertTrue(steps.resolve(ModelSteps.RULE_EXTRACTION, prompt, "claude-haiku-5-5").prompt.structuredOutput)
    }

    @Test
    fun `each step follows its own flag and the Anthropic model is built once`() {
        var builds = 0
        val steps = steps(mapOf(ModelSteps.READING to " Anthropic ", ModelSteps.ANSWER to "bedrock")) { builds++ }

        assertSame(anthropic, steps.resolve(ModelSteps.READING, prompt, "claude-haiku-5-5").chatModel)
        assertSame(bedrock, steps.resolve(ModelSteps.ANSWER, prompt, "claude-haiku-5-5").chatModel)
        assertSame(bedrock, steps.resolve(ModelSteps.RULE_EXTRACTION, prompt, "claude-haiku-5-5").chatModel)
        steps.resolve(ModelSteps.READING, prompt, "claude-haiku-5-5")
        assertEquals(1, builds)
    }

    @Test
    fun `an unknown provider fails`() {
        val error = assertThrows<IllegalArgumentException> {
            steps(mapOf(ModelSteps.READING to "vertex")).resolve(ModelSteps.READING, prompt, "x")
        }
        assertTrue(error.message!!.contains("vertex"))
    }

    @Test
    fun `the Anthropic model needs the API key, which never appears in the error`() {
        val error = assertThrows<IllegalStateException> { anthropicChatModel(" ") }
        assertTrue(error.message!!.contains("ANTHROPIC_API_KEY"))
    }

    @Test
    fun `the Anthropic model is built from the key without calling the API`() {
        assertTrue(anthropicChatModel("test-key") is AnthropicChatModel)
    }

    @Test
    fun `the Anthropic settings never print the key`() {
        assertFalse(AnthropicProperties(apiKey = "secret-value").toString().contains("secret-value"))
    }
}
