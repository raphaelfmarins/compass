package ai.voxa.compass.service

import ai.voxa.compass.Fixtures
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.Section
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PolicyFilePipelineTest {
    private val companyId = "company-1"
    private val fileId = UUID.randomUUID()
    private val json = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()

    private val files = mockk<FileStorage>()
    private val results = InMemoryResults()
    private val textExtractor = mockk<TextExtractor>()
    private val ruleExtractor = mockk<RuleExtractor>()
    private val processing = mockk<PolicyProcessingService>(relaxed = true)
    private val pipeline = PolicyFilePipeline(files, results, textExtractor, ruleExtractor, processing, json)

    private val usPto = Fixtures.policy("08-us-paid-time-off.md")

    init {
        every { processing.draftFile(fileId) } returns
            PolicyFile(fileId, "us-pto.txt", usPto.length.toLong(), Instant.parse("2026-11-01T00:00:00Z"))
        every { files.read(companyId, fileId) } returns usPto.toByteArray()
    }

    private fun sections(key: String): List<Section> =
        json.readValue(results.getResult(key), object : TypeReference<List<Section>>() {})

    @Test
    fun `extracts sections from the original and reports read and extracted progress`() {
        every { textExtractor.extract("us-pto.txt", any()) } returns usPto

        val key = pipeline.extractSections(companyId, fileId)

        val titles = sections(key).map { it.title }
        assertTrue("2. Accrual" in titles && "3. Carryover and payout" in titles, "titles: $titles")
        verifyOrder {
            processing.reportProgress(fileId, 10)
            processing.reportProgress(fileId, 40)
        }
    }

    @Test
    fun `a file without text is unprocessable`() {
        every { textExtractor.extract(any(), any()) } returns " \n "

        val error = assertThrows<UnprocessableFileException> { pipeline.extractSections(companyId, fileId) }

        assertEquals("The file has no readable text", error.message)
        verify(exactly = 0) { processing.reportProgress(fileId, 40) }
    }

    @Test
    fun `a file that left the draft stops before reading`() {
        every { processing.draftFile(fileId) } throws NotFoundException("File not found in the draft")

        assertThrows<NotFoundException> { pipeline.extractSections(companyId, fileId) }
        verify(exactly = 0) { files.read(any(), any()) }
    }

    @Test
    fun `extracts rules per chunk, keeping only well formed rules for supported countries`() {
        val sectionsKey = results.putResult(companyId, fileId, "sections.json", json.writeValueAsBytes(listOf(Section("2. Accrual", "text"))))
        every { ruleExtractor.extract(any()) } returns listOf(
            ExtractedRule(" PTO accrual ", "us", " hourly-full-time ", " 1 hour per 20 hours worked. ", " 2. Accrual "),
            ExtractedRule("PTO accrual", "US", "hourly-full-time", "1 hour per 20 hours worked.", "2. Accrual"),
            ExtractedRule("pto carryover", "US", "", "Up to 40 hours carry over.", ""),
            ExtractedRule("pto", "DE", null, "Not a supported country.", null),
            ExtractedRule(" ", "US", null, "No topic.", null),
            ExtractedRule("pto", "US", null, " ", null),
        )
        var chunks = 0

        val rulesKey = pipeline.extractRules(companyId, fileId, sectionsKey) { chunks++ }

        val rules = json.readValue(results.getResult(rulesKey), object : TypeReference<List<ExtractedRule>>() {})
        assertEquals(
            listOf(
                ExtractedRule("PTO accrual", "US", "hourly-full-time", "1 hour per 20 hours worked.", "2. Accrual"),
                ExtractedRule("pto carryover", "US", null, "Up to 40 hours carry over.", null),
            ),
            rules,
        )
        assertEquals(1, chunks)
        verify { processing.reportProgress(fileId, 90) }
    }

    @Test
    fun `stores the extracted rules on the draft file`() {
        val rules = listOf(ExtractedRule("pto carryover", "US", null, "Up to 40 hours carry over.", "3. Carryover"))
        val rulesKey = results.putResult(companyId, fileId, "rules.json", json.writeValueAsBytes(rules))
        val stored = slot<List<ExtractedRule>>()
        every { processing.complete(fileId, capture(stored)) } returns Unit

        pipeline.storeRules(fileId, rulesKey)

        assertEquals(rules, stored.captured)
    }

    @Test
    fun `fails the file and discards intermediate results`() {
        results.putResult(companyId, fileId, "sections.json", byteArrayOf(1))

        pipeline.fail(fileId, "Could not read text from this file")
        pipeline.discardResults(companyId, fileId)

        verify { processing.fail(fileId, "Could not read text from this file") }
        assertTrue(results.isEmpty())
    }

    private class InMemoryResults : ProcessingStorage {
        private val objects = mutableMapOf<String, ByteArray>()

        override fun putResult(companyId: String, fileId: UUID, name: String, content: ByteArray): String =
            "$companyId/processing/$fileId/$name".also { objects[it] = content }

        override fun getResult(key: String): ByteArray = objects.getValue(key)

        override fun deleteResults(companyId: String, fileId: UUID) {
            objects.keys.removeIf { it.startsWith("$companyId/processing/$fileId/") }
        }

        fun isEmpty() = objects.isEmpty()
    }
}
