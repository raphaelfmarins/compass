package ai.voxa.compass.config

import ai.voxa.compass.repository.ChatModelRuleExtractor
import ai.voxa.compass.repository.PromptVersion
import ai.voxa.compass.service.RuleExtractor
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.core.io.ResourceLoader

@Configuration
@Profile(WORKER_PROFILE)
class RuleExtractionConfig {
    @Bean
    fun ruleExtractor(
        modelSteps: ModelSteps,
        properties: RuleExtractionProperties,
        anthropic: AnthropicProperties,
        resources: ResourceLoader,
    ): RuleExtractor {
        val prompt = PromptVersion.load(resources.getResource(properties.prompt))
        val model = properties.model?.takeIf { it.isNotBlank() } ?: prompt.model
        val step = modelSteps.resolve(ModelSteps.RULE_EXTRACTION, prompt.copy(model = model), anthropic.ruleExtractionModel)
        return ChatModelRuleExtractor(step.chatModel, step.prompt)
    }
}
