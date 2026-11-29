package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.Scope
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals

class RuleIndexingTest {
    private val embeddings = mockk<Embeddings>()
    private val index = mockk<RuleIndex>(relaxed = true)
    private val indexing = RuleIndexing(embeddings, index)

    private val rules = (1..40).map { Rule("topic $it", Scope("BR", "CLT"), "text $it", "f.md", "$it") }

    @Test
    fun `embeds only rules without an embedding, in batches, with topic, contract and section`() {
        val missing = rules.drop(5).map { it.id }.toSet()
        every { index.missing(any()) } returns missing
        val texts = mutableListOf<List<String>>()
        every { embeddings.documents(capture(texts)) } answers { firstArg<List<String>>().map { FloatArray(1024) } }
        val stored = mutableListOf<Map<UUID, FloatArray>>()
        every { index.store(capture(stored)) } returns Unit

        assertEquals(35, indexing.index(rules + rules.last()))

        assertEquals(listOf(32, 3), texts.map { it.size })
        assertEquals("topic 6\nCLT\n6\ntext 6", texts.first().first())
        assertEquals(missing, stored.flatMap { it.keys }.toSet())
    }

    @Test
    fun `quiet indexing only logs failures`() {
        every { index.missing(any()) } returns rules.map { it.id }.toSet()
        every { embeddings.documents(any()) } throws IllegalStateException("down")

        indexing.indexQuietly(rules)

        verify(exactly = 0) { index.store(any()) }
    }

    @Test
    fun `nothing to index calls nothing`() {
        every { index.missing(any()) } returns emptySet()

        assertEquals(0, indexing.index(rules))
        verify(exactly = 0) { embeddings.documents(any()) }
    }
}
