package ai.voxa.compass.config

import dev.openfeature.sdk.Client
import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.providers.memory.Flag
import dev.openfeature.sdk.providers.memory.InMemoryProvider
import org.springframework.ai.chat.model.ChatModel
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** OpenFeature flags; values come from configuration until a flag service becomes the provider. */
@Configuration
class FlagsConfig {
    @Bean
    fun featureFlags(properties: FlagProperties): Client = staticFlags(DOMAIN, properties.values)

    @Bean
    fun modelSteps(featureFlags: Client, chatModel: ChatModel, anthropic: AnthropicProperties): ModelSteps =
        ModelSteps(featureFlags, chatModel) { anthropicChatModel(anthropic.apiKey) }

    private companion object {
        const val DOMAIN = "compass"
    }
}

/** An OpenFeature client whose string flags always resolve to [values]. */
fun staticFlags(domain: String, values: Map<String, String>): Client {
    val flags = values.mapValues { (_, value) -> Flag.builder<String>().variant(value, value).defaultVariant(value).build() }
    val api = OpenFeatureAPI.getInstance()
    api.setProviderAndWait(domain, InMemoryProvider(flags))
    return api.getClient(domain)
}
