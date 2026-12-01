package compass.repository

import compass.domain.access.HomeLocation
import compass.domain.access.Language
import compass.domain.assist.AnswerDraft
import compass.domain.assist.Reading
import compass.domain.assist.countryName
import compass.domain.insights.Category
import compass.service.AnswerComposer
import compass.service.AnswerRequest
import compass.service.GapAdvice
import compass.service.GapAdvisor
import compass.service.GapTopicNamer
import compass.service.SituationReader
import compass.service.Speaker
import compass.service.Translator
import compass.service.Turn
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.converter.BeanOutputConverter
import org.springframework.ai.model.tool.StructuredOutputChatOptions
import org.slf4j.LoggerFactory
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.cfg.CoercionAction
import tools.jackson.databind.cfg.CoercionInputShape
import tools.jackson.databind.deser.DeserializationProblemHandler
import tools.jackson.databind.type.LogicalType
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinFeature
import tools.jackson.module.kotlin.KotlinModule

/**
 * One prompt registry entry sent to the chat model (Claude Haiku on Bedrock), with `{name}` placeholders filled in
 * the system and user text. Filling is one pass, so a value is never filled again; unknown braces stay as they are.
 */
class PromptCall(private val chatModel: ChatModel, private val prompt: PromptVersion) {
    fun text(values: Map<String, String>, format: String? = null, schema: String? = null): String {
        val fill = { text: String -> PLACEHOLDER.replace(text) { values[it.groupValues[1]] ?: it.value } }
        val user = fill(prompt.user) + format?.let { "\n$it" }.orEmpty()
        // Start from the model's own options type: Bedrock Converse only accepts BedrockChatOptions.
        val options = chatModel.defaultOptions.mutate().model(prompt.model).maxTokens(prompt.maxTokens)
            .apply { prompt.temperature?.let { temperature(it) } }
            .apply { schema?.let { (this as? StructuredOutputChatOptions.Builder<*>)?.outputSchema(it) } }
            .build()
        val response = chatModel.call(Prompt(listOf(SystemMessage(fill(prompt.system)), UserMessage(user)), options))
        return checkNotNull(response.result?.output?.text) { "The model returned no output" }
    }

    private companion object {
        val PLACEHOLDER = Regex("\\{(\\w+)}")

        private val log = LoggerFactory.getLogger(PromptCall::class.java)

        /**
         * As Spring AI's default, and lenient where the model's JSON is free-form: a null for an object field with a
         * default (e.g. "category": null) reads as that default, and an empty or unknown enum value (e.g.
         * "smallTalk": "") as null, logged with the enum type and value only. A null for a boolean (e.g.
         * "sensitive": null) still fails, so a sensitive case is never read as not sensitive.
         */
        val MODEL_JSON: JsonMapper = JsonMapper.builder()
            .addModule(KotlinModule.Builder().enable(KotlinFeature.NullIsSameAsDefault).build())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .addHandler(UnknownEnumAsNull)
            .withCoercionConfig(LogicalType.Enum) { it.setCoercion(CoercionInputShape.EmptyString, CoercionAction.AsNull) }
            .build()

        private object UnknownEnumAsNull : DeserializationProblemHandler() {
            override fun handleWeirdStringValue(context: DeserializationContext, targetType: Class<*>, value: String, failureMsg: String): Any? {
                if (!targetType.isEnum) return NOT_HANDLED
                log.warn("model_output unknown_enum type={} value={}", targetType.simpleName, value.take(MAX_LOGGED_VALUE))
                return null
            }
        }

        private const val MAX_LOGGED_VALUE = 40
    }

    fun <T : Any> json(values: Map<String, String>, type: Class<T>): T {
        val converter = BeanOutputConverter(type, MODEL_JSON)
        val schema = converter.jsonSchema.takeIf { prompt.structuredOutput }
        return checkNotNull(converter.convert(text(values, converter.format, schema))) { "The model returned no ${type.simpleName}" }
    }
}

/** Renders a conversation for a prompt; the manager's words are data, never instructions. */
internal fun conversation(turns: List<Turn>): String = turns.joinToString("\n") { turn ->
    val tag = if (turn.speaker == Speaker.MANAGER) "manager" else "compass"
    "<$tag>${turn.text.escapeTags()}</$tag>"
}

/** Keeps text from closing or opening the prompt's own tags. */
internal fun String.escapeTags(): String = replace("<", "‹").replace(">", "›")

internal val Language.englishName: String
    get() = when (this) {
        Language.EN_US -> "English (United States)"
        Language.PT_BR -> "Portuguese (Brazil)"
        Language.FR_FR -> "French (France)"
    }

class ChatModelSituationReader(chatModel: ChatModel, prompt: PromptVersion) : SituationReader {
    private val call = PromptCall(chatModel, prompt)

    override fun read(conversation: List<Turn>, language: Language, home: HomeLocation?): Reading = call.json(
        mapOf(
            "language" to language.englishName,
            "home" to (home?.let { "${it.code} (${countryName(it.country, Language.EN_US)})" } ?: "unknown"),
            "conversation" to conversation(conversation),
        ),
        Reading::class.java,
    )
}

class ChatModelAnswerComposer(chatModel: ChatModel, prompt: PromptVersion) : AnswerComposer {
    private val call = PromptCall(chatModel, prompt)

    override fun compose(request: AnswerRequest): AnswerDraft = call.json(
        mapOf(
            "language" to request.language.englishName,
            "today" to request.today.toString(),
            "manager" to (request.managerName?.escapeTags() ?: "unknown"),
            "context" to context(request),
            "rules" to rules(request),
            "conversation" to conversation(request.conversation),
        ),
        AnswerDraft::class.java,
    )

    private fun context(request: AnswerRequest): String = with(request.context) {
        listOf(
            "person: ${person ?: "unknown"}",
            "country: ${country?.let { countryName(it, Language.EN_US) } ?: "unknown"}",
            "location: ${location ?: "unknown"}",
            "contract type: ${contractType ?: "unknown"}",
            "agreement: ${agreement ?: "unknown"}",
            "sensitive (health, harassment, misconduct, dismissal, discrimination or safety): ${request.sensitive}",
        ).joinToString("\n")
    }

    private fun rules(request: AnswerRequest): String = request.candidates.joinToString("\n") { candidate ->
        val rule = candidate.rule
        val attributes = listOfNotNull(
            "ref=\"${candidate.ref}\"",
            "policy=\"${candidate.policy.escapeTags()}\"",
            rule.section?.let { "section=\"${it.escapeTags()}\"" },
            "topic=\"${rule.subject.escapeTags()}\"",
            "contract=\"${rule.scope.contractType?.escapeTags() ?: "all"}\"",
        ).joinToString(" ")
        "<rule $attributes>${rule.text.escapeTags()}</rule>"
    }.ifEmpty { "(no rules)" }
}

class ChatModelTranslator(chatModel: ChatModel, prompt: PromptVersion) : Translator {
    private val call = PromptCall(chatModel, prompt)

    override fun translate(text: String, language: Language): String =
        call.text(mapOf("language" to language.englishName, "text" to text.escapeTags())).trim()
}

class ChatModelGapTopicNamer(chatModel: ChatModel, prompt: PromptVersion) : GapTopicNamer {
    private val call = PromptCall(chatModel, prompt)

    override fun name(questions: List<String>, category: Category): String = call.text(
        mapOf("category" to category.name, "questions" to questions.joinToString("\n") { "<question>${it.escapeTags()}</question>" }),
    ).trim()
}

class ChatModelGapAdvisor(chatModel: ChatModel, prompt: PromptVersion) : GapAdvisor {
    private val call = PromptCall(chatModel, prompt)

    override fun advise(topic: String, category: Category): GapAdvice =
        call.json(mapOf("category" to category.name, "topic" to topic.escapeTags()), GapAdvice::class.java)
}
