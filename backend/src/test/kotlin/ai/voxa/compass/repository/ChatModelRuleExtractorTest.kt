package ai.voxa.compass.repository

import ai.voxa.compass.Fixtures
import ai.voxa.compass.domain.policy.PolicySections
import ai.voxa.compass.service.ExtractedRule
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.messages.MessageType
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.model.Generation
import org.springframework.ai.chat.prompt.ChatOptions
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.core.io.ClassPathResource
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatModelRuleExtractorTest {
    private val prompt = PromptVersion.load(ClassPathResource("prompts/rule-extraction/v1.yml"))
    private val chatModel = mockk<ChatModel> { every { defaultOptions } returns ChatOptions.builder().build() }
    private val extractor = ChatModelRuleExtractor(chatModel, prompt)
    private val sections = PolicySections.split(Fixtures.policy("08-us-paid-time-off.md")).take(3)

    private fun replies(text: String): Prompt {
        val sent = slot<Prompt>()
        every { chatModel.call(capture(sent)) } returns ChatResponse(listOf(Generation(AssistantMessage(text))))
        extractor.extract(sections)
        return sent.captured
    }

    @Test
    fun `loads the versioned prompt with its model and settings`() {
        assertEquals("rule-extraction", prompt.id)
        assertEquals(1, prompt.version)
        assertTrue(prompt.model.contains("claude-haiku"))
        assertTrue(prompt.user.contains("{sections}"))
    }

    @Test
    fun `sends the sections with the system prompt, model and JSON format`() {
        val sent = replies("""{"rules": []}""")

        assertEquals(prompt.model, sent.options?.model)
        assertEquals(prompt.maxTokens, sent.options?.maxTokens)
        assertEquals(listOf(MessageType.SYSTEM, MessageType.USER), sent.instructions.map { it.messageType })
        val user = sent.instructions[1].text.orEmpty()
        assertTrue(user.contains("<title>1. Scope</title>"))
        assertTrue(user.contains("1 hour of PTO for every 20 hours worked") || user.contains("This policy applies"))
        assertTrue(user.contains("\"rules\""), "format instructions with the JSON schema")
    }

    @Test
    fun `parses the structured rules from the reply`() {
        val reply = """
            ```json
            {"rules": [
              {"topic": "TIME_OFF", "subject": "pto accrual", "countries": ["US"], "contractType": "hourly-full-time",
               "text": "Hourly full-time employees accrue 1 hour of PTO for every 20 hours worked.", "section": "2. Accrual"},
              {"topic": "TIME_OFF", "subject": "pto eligibility", "countries": ["BR", "FR", "US"], "text": "PTO may be used after 60 days.", "section": "2. Accrual"}
            ]}
            ```
        """.trimIndent()
        every { chatModel.call(any<Prompt>()) } returns ChatResponse(listOf(Generation(AssistantMessage(reply))))

        val rules = extractor.extract(sections)

        assertEquals(
            listOf(
                ExtractedRule(
                    "TIME_OFF", "pto accrual", listOf("US"), "hourly-full-time",
                    "Hourly full-time employees accrue 1 hour of PTO for every 20 hours worked.", "2. Accrual",
                ),
                ExtractedRule("TIME_OFF", "pto eligibility", listOf("BR", "FR", "US"), null, "PTO may be used after 60 days.", "2. Accrual"),
            ),
            rules,
        )
    }

    @Test
    fun `an invalid reply fails so the activity retries`() {
        every { chatModel.call(any<Prompt>()) } returns ChatResponse(listOf(Generation(AssistantMessage("not json"))))

        assertThrows<RuntimeException> { extractor.extract(sections) }
    }
}
