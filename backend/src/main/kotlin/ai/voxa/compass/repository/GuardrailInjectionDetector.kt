package ai.voxa.compass.repository

import ai.voxa.compass.service.InjectionDetector
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
import software.amazon.awssdk.services.bedrockruntime.model.GuardrailContentBlock
import software.amazon.awssdk.services.bedrockruntime.model.GuardrailContentFilterType
import software.amazon.awssdk.services.bedrockruntime.model.GuardrailContentSource
import software.amazon.awssdk.services.bedrockruntime.model.GuardrailTextBlock

/**
 * Bedrock Guardrails with only the prompt-attack filter (managed by Terraform), applied to document text as
 * model input through ApplyGuardrail, so no model is invoked.
 */
class GuardrailInjectionDetector(
    private val client: BedrockRuntimeClient,
    private val guardrailId: String,
    private val guardrailVersion: String,
) : InjectionDetector {
    override fun containsInjection(text: String): Boolean {
        val response = client.applyGuardrail { request ->
            request.guardrailIdentifier(guardrailId)
                .guardrailVersion(guardrailVersion)
                .source(GuardrailContentSource.INPUT)
                .content(GuardrailContentBlock.fromText(GuardrailTextBlock.builder().text(text).build()))
        }
        return response.assessments().any { assessment ->
            assessment.contentPolicy()?.filters().orEmpty().any {
                it.type() == GuardrailContentFilterType.PROMPT_ATTACK && it.detected() != false
            }
        }
    }
}
