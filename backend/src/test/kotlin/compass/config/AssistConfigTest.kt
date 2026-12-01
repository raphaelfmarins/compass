package compass.config

import compass.domain.access.Language
import compass.service.AnswerRequest
import compass.service.Speaker
import compass.service.Turn
import compass.domain.situation.SituationContext
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.model.Generation
import org.springframework.ai.chat.prompt.ChatOptions
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.core.io.DefaultResourceLoader
import java.time.LocalDate
import kotlin.test.assertEquals

class AssistConfigTest {
    private val sent = mutableListOf<Prompt>()
    private val chatModel = mockk<ChatModel> {
        every { defaultOptions } returns ChatOptions.builder().build()
        val prompt = slot<Prompt>()
        every { call(capture(prompt)) } answers {
            sent += prompt.captured
            ChatResponse(listOf(Generation(AssistantMessage("""{"verdict": "Yes", "route": "SELF_SERVICE"}"""))))
        }
    }

    private fun models(properties: AssistProperties, flags: Map<String, String> = emptyMap()): Pair<String?, String?> {
        val config = AssistConfig(properties, AnthropicProperties(readingModel = "claude-haiku-5-5", answerModel = "claude-sonnet-5"), DefaultResourceLoader())
        val steps = ModelSteps(staticFlags("assist-config-test", flags), chatModel) { chatModel }
        val turns = listOf(Turn(Speaker.MANAGER, "Can Marcos take 3 weeks?"))
        config.situationReader(steps).read(turns, Language.EN_US, null)
        config.answerComposer(steps).compose(AnswerRequest(Language.EN_US, null, SituationContext(), emptyList(), turns, false, LocalDate.EPOCH))
        return sent[0].options?.model to sent[1].options?.model
    }

    private fun properties(model: String? = null, reading: String? = null, answer: String? = null) = AssistProperties(
        "classpath:prompts/situation-reading/v4.yml", "classpath:prompts/answer/v4.yml", "classpath:prompts/source-translation/v2.yml",
        model, reading, answer,
        gapTopicPrompt = "classpath:prompts/gap-topic/v1.yml", gapAdvicePrompt = "classpath:prompts/gap-advice/v1.yml",
    )

    @Test
    fun `the prompts' model by default`() {
        assertEquals("us.anthropic.claude-haiku-5-5" to "us.anthropic.claude-haiku-5-5", models(properties()))
    }

    @Test
    fun `one model for the pipeline`() {
        assertEquals("haiku-4-5" to "haiku-4-5", models(properties(model = "haiku-4-5")))
    }

    @Test
    fun `a model per step wins over the pipeline's, blank values are ignored`() {
        assertEquals("gpt-oss-20b" to "haiku-4-5", models(properties(model = "haiku-4-5", reading = "gpt-oss-20b", answer = " ")))
    }

    @Test
    fun `a step flagged for anthropic uses its Anthropic model id and sends no temperature`() {
        val models = models(properties(model = "haiku-4-5"), mapOf(ModelSteps.ANSWER to "anthropic"))

        assertEquals("haiku-4-5" to "claude-sonnet-5", models)
        assertEquals(0.0, sent[0].options?.temperature)
        assertEquals(null, sent[1].options?.temperature)
    }
}
