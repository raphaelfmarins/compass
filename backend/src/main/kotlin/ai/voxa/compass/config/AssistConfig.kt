package ai.voxa.compass.config

import ai.voxa.compass.repository.ChatModelAnswerComposer
import ai.voxa.compass.repository.ChatModelSituationReader
import ai.voxa.compass.repository.ChatModelTranslator
import ai.voxa.compass.repository.HttpEmbeddings
import ai.voxa.compass.repository.KeyWrapper
import ai.voxa.compass.repository.KmsKeyWrapper
import ai.voxa.compass.repository.LocalKeyWrapper
import ai.voxa.compass.repository.PromptVersion
import ai.voxa.compass.service.AnswerComposer
import ai.voxa.compass.service.Embeddings
import ai.voxa.compass.service.ReplyTranslator
import ai.voxa.compass.service.RuleTranslationService
import ai.voxa.compass.service.RuleTranslationStore
import ai.voxa.compass.service.SituationReader
import ai.voxa.compass.service.Translator
import org.springframework.ai.chat.model.ChatModel
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ResourceLoader
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.kms.KmsClient
import java.security.MessageDigest
import java.util.Base64

/**
 * The manager answer pipeline's adapters: prompts on Claude Haiku (reading and answer on the provider their flag picks,
 * translation on Bedrock), the embeddings service and history keys.
 */
@Configuration
class AssistConfig(
    private val properties: AssistProperties,
    private val anthropic: AnthropicProperties,
    private val resources: ResourceLoader,
) {
    @Bean
    fun situationReader(modelSteps: ModelSteps): SituationReader =
        modelSteps.resolve(ModelSteps.READING, prompt(properties.readingPrompt, properties.readingModel), anthropic.readingModel)
            .let { ChatModelSituationReader(it.chatModel, it.prompt) }

    @Bean
    fun answerComposer(modelSteps: ModelSteps): AnswerComposer =
        modelSteps.resolve(ModelSteps.ANSWER, prompt(properties.answerPrompt, properties.answerModel), anthropic.answerModel)
            .let { ChatModelAnswerComposer(it.chatModel, it.prompt) }

    @Bean
    fun translator(chatModel: ChatModel): Translator = ChatModelTranslator(chatModel, prompt(properties.translationPrompt))

    @Bean
    fun replyTranslator(translator: Translator): ReplyTranslator =
        ReplyTranslator(translator, properties.translationParallelism, properties.translationTimeout)

    @Bean
    fun ruleTranslations(translator: Translator, store: RuleTranslationStore, ruleTranslation: RuleTranslationProperties) =
        RuleTranslationService(translator, store, ruleTranslation.parallelism)

    @Bean
    fun embeddings(embeddings: EmbeddingsProperties): Embeddings = HttpEmbeddings.create(embeddings.url, embeddings.timeout, embeddings.queryTimeout)

    @Bean
    fun keyWrapper(history: HistoryProperties, storage: StorageProperties): KeyWrapper =
        if (history.kmsKeyArn.isNotBlank()) {
            KmsKeyWrapper(KmsClient.builder().region(Region.of(storage.region)).build(), history.kmsKeyArn)
        } else {
            LocalKeyWrapper(localKey(history.localKey))
        }

    /** The prompt with its model overridden by the step's model, else the pipeline's, when set. */
    private fun prompt(location: String, stepModel: String? = null): PromptVersion {
        val prompt = PromptVersion.load(resources.getResource(location))
        val model = listOfNotNull(stepModel, properties.model).firstOrNull { it.isNotBlank() }
        return model?.let { prompt.copy(model = it) } ?: prompt
    }

    /** Local runs only: never used in AWS, where Terraform sets the KMS key. */
    private fun localKey(configured: String): ByteArray =
        if (configured.isNotBlank()) {
            Base64.getDecoder().decode(configured)
        } else {
            MessageDigest.getInstance("SHA-256").digest(LOCAL_ONLY_SEED.toByteArray())
        }

    private companion object {
        const val LOCAL_ONLY_SEED = "compass-local-history-key"
    }
}
