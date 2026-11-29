package ai.voxa.compass.config

import ai.voxa.compass.repository.PromptVersion
import dev.openfeature.sdk.Client
import org.springframework.ai.anthropic.AnthropicChatModel
import org.springframework.ai.anthropic.AnthropicChatOptions
import org.springframework.ai.chat.model.ChatModel
import java.time.Duration

/** Where a model step runs: Claude on Amazon Bedrock (default) or on the Anthropic API. */
enum class ModelProvider {
    BEDROCK,
    ANTHROPIC,
    ;

    companion object {
        fun of(value: String): ModelProvider = entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
            ?: throw IllegalArgumentException("Unknown model provider '$value': use bedrock or anthropic")
    }
}

/** A model step's chat model with the prompt to send it. */
data class StepModel(val chatModel: ChatModel, val prompt: PromptVersion)

/**
 * Chooses each model step's provider from its OpenFeature flag ([READING], [ANSWER], [RULE_EXTRACTION]; bedrock when
 * unset). The Anthropic model is built on first use, so its API key is needed only when a flag selects it.
 */
class ModelSteps(private val flags: Client, private val bedrock: ChatModel, anthropic: () -> ChatModel) {
    private val anthropic by lazy(anthropic)

    /**
     * [prompt] as is on Bedrock. On Anthropic: [anthropicModel], no temperature (that API rejects it for current models)
     * and, for the [STRUCTURED] steps, structured outputs: there Claude Haiku 5.5 sometimes writes invalid JSON when
     * only asked for it. The answer's schema is too complex for the API's structured outputs, so it is only asked.
     */
    fun resolve(flag: String, prompt: PromptVersion, anthropicModel: String): StepModel =
        when (ModelProvider.of(flags.getStringValue(flag, ModelProvider.BEDROCK.name))) {
            ModelProvider.BEDROCK -> StepModel(bedrock, prompt)
            ModelProvider.ANTHROPIC -> StepModel(
                anthropic,
                prompt.copy(model = anthropicModel, temperature = null, structuredOutput = flag in STRUCTURED),
            )
        }

    companion object {
        private val STRUCTURED = setOf("reading-provider", "rule-extraction-provider")

        const val READING = "reading-provider"
        const val ANSWER = "answer-provider"
        const val RULE_EXTRACTION = "rule-extraction-provider"
    }
}

/**
 * Claude on the Anthropic API, with thinking off as on Bedrock today (thinking tokens would also count toward the
 * prompts' max tokens). Fails when [apiKey] is blank; the key never appears in errors or logs.
 */
fun anthropicChatModel(apiKey: String): ChatModel {
    check(apiKey.isNotBlank()) { "ANTHROPIC_API_KEY is required when a model step's provider flag is anthropic" }
    val options = AnthropicChatOptions.builder().apiKey(apiKey).thinkingDisabled().timeout(Duration.ofMinutes(2)).build()
    return AnthropicChatModel.builder().options(options).build()
}
