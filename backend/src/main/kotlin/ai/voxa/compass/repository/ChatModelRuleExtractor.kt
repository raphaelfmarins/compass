package ai.voxa.compass.repository

import ai.voxa.compass.domain.policy.Section
import ai.voxa.compass.service.ExtractedRule
import ai.voxa.compass.service.RuleExtractor
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.prompt.ChatOptions
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.converter.BeanOutputConverter
import org.springframework.core.io.Resource
import org.yaml.snakeyaml.Yaml

/** A prompt registry entry: prompt text, model and settings, versioned together under `prompts/`. */
data class PromptVersion(
    val id: String,
    val version: Int,
    val model: String,
    val maxTokens: Int,
    val system: String,
    val user: String,
) {
    companion object {
        fun load(resource: Resource): PromptVersion {
            val entry: Map<String, Any> = resource.inputStream.use { Yaml().load(it) }
            return PromptVersion(
                id = entry.getValue("id") as String,
                version = entry.getValue("version") as Int,
                model = entry.getValue("model") as String,
                maxTokens = entry.getValue("max-tokens") as Int,
                system = entry.getValue("system") as String,
                user = entry.getValue("user") as String,
            )
        }
    }
}

/** Rules from a language model (Claude Haiku on Bedrock in production), with structured JSON output. */
class ChatModelRuleExtractor(private val chatModel: ChatModel, private val prompt: PromptVersion) : RuleExtractor {
    private val converter = BeanOutputConverter(ExtractedRules::class.java)

    override fun extract(sections: List<Section>): List<ExtractedRule> {
        val user = prompt.user.replace(SECTIONS_PLACEHOLDER, render(sections)) + "\n" + converter.format
        val options = ChatOptions.builder().model(prompt.model).maxTokens(prompt.maxTokens).build()
        val response = chatModel.call(Prompt(listOf(SystemMessage(prompt.system), UserMessage(user)), options))
        val text = checkNotNull(response.result?.output?.text) { "The model returned no output" }
        return converter.convert(text)?.rules.orEmpty()
    }

    private fun render(sections: List<Section>) = sections.joinToString("\n\n") { section ->
        listOfNotNull("<section>", section.title?.let { "<title>$it</title>" }, section.text, "</section>")
            .joinToString("\n")
    }

    data class ExtractedRules(val rules: List<ExtractedRule> = emptyList())

    private companion object {
        const val SECTIONS_PLACEHOLDER = "{sections}"
    }
}
