package ai.voxa.compass.repository

import ai.voxa.compass.domain.policy.Section
import ai.voxa.compass.service.ExtractedRule
import ai.voxa.compass.service.RuleExtractor
import org.springframework.ai.chat.model.ChatModel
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
    /** Sampling temperature; the model's default when absent. */
    val temperature: Double? = null,
    /** Constrains JSON replies to the reply type's schema (structured outputs) instead of only asking for it. */
    val structuredOutput: Boolean = false,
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
                temperature = (entry["temperature"] as Number?)?.toDouble(),
            )
        }
    }
}

/** Rules from a language model (Claude Haiku on Bedrock in production), with structured JSON output. */
class ChatModelRuleExtractor(chatModel: ChatModel, prompt: PromptVersion) : RuleExtractor {
    private val call = PromptCall(chatModel, prompt)

    override fun extract(sections: List<Section>): List<ExtractedRule> =
        call.json(mapOf("sections" to render(sections)), ExtractedRules::class.java).rules

    private fun render(sections: List<Section>) = sections.joinToString("\n\n") { section ->
        listOfNotNull("<section>", section.title?.let { "<title>$it</title>" }, section.text, "</section>")
            .joinToString("\n")
    }

    data class ExtractedRules(val rules: List<ExtractedRule> = emptyList())
}
