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
    fun `reports after each batch how many rules have an embedding, counting those indexed before`() {
        every { index.missing(any()) } returns rules.drop(5).map { it.id }.toSet()
        every { embeddings.documents(any()) } answers { firstArg<List<String>>().map { FloatArray(1024) } }
        val reports = mutableListOf<Pair<Int, Int>>()

        indexing.index(rules) { indexed, total -> reports += indexed to total }

        assertEquals(listOf(37 to 40, 40 to 40), reports)
    }

    @Test
    fun `a failed batch keeps the batches stored before it`() {
        every { index.missing(any()) } returns rules.map { it.id }.toSet()
        var calls = 0
        every { embeddings.documents(any()) } answers {
            check(++calls == 1) { "down" }
            firstArg<List<String>>().map { FloatArray(1024) }
        }

        runCatching { indexing.index(rules) }

        verify(exactly = 1) { index.store(any()) }
    }

    @Test
    fun `nothing to index calls nothing`() {
        every { index.missing(any()) } returns emptySet()

        assertEquals(0, indexing.index(rules))
        verify(exactly = 0) { embeddings.documents(any()) }
    }
}
