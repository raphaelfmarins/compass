package compass.domain.insights

import compass.domain.insights.Category.OTHER
import compass.domain.insights.Category.PAY
import compass.domain.insights.Category.TIME_OFF
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GapsTest {
    private val now = Instant.parse("2026-11-26T12:00:00Z")

    private fun topic(title: String) = GapTopic(UUID.randomUUID(), title, "Diagnosis of $title", "Impact of $title", "Action for $title")

    /** [questions] questions on [topic] from [managers] distinct managers, in [category]. */
    private fun asked(topic: GapTopic, managers: Int, questions: Int = managers, category: Category = TIME_OFF) =
        (0 until questions).map { GapQuestion(topic.id, "BR", category, "manager-${it % managers}", now) }

    @Test
    fun `shows topics asked by at least 5 managers, most asked first, counting questions`() {
        val donation = topic("Leave for blood donation")
        val moving = topic("Leave for moving house")
        val small = topic("Pet adoption leave")

        val gaps = Gaps.top(asked(donation, 5) + asked(moving, 5, questions = 8) + asked(small, 4, questions = 20), listOf(donation, moving, small))

        assertEquals(listOf(moving to 8, donation to 5), gaps.map { it.topic to it.count })
    }

    @Test
    fun `keeps the 3 most asked, ties by topic id whatever the language of the titles`() {
        val topics = (1..4).map { GapTopic(UUID.fromString("00000000-0000-4000-8000-00000000000$it"), "T$it", "d", "i", "a") }
        val questions = asked(topics[3], 5, questions = 9) + topics.take(3).reversed().flatMap { asked(it, 5) }

        assertEquals(listOf("T4", "T1", "T2"), Gaps.top(questions, topics).map { it.topic.title })
    }

    @Test
    fun `a topic's category is its most frequent one`() {
        val donation = topic("Leave for blood donation")
        val questions = asked(donation, 5, category = OTHER) + asked(donation, 3, category = PAY)

        assertEquals(OTHER, Gaps.top(questions, listOf(donation)).single().category)
    }

    @Test
    fun `questions of an unknown topic are ignored`() {
        assertEquals(emptyList(), Gaps.top(asked(topic("Gone"), 6), emptyList()))
    }

    @Test
    fun `similar topics are the same from 0_85 cosine similarity`() {
        assertTrue(Gaps.sameTopic(0.85))
        assertTrue(Gaps.sameTopic(0.97))
        assertFalse(Gaps.sameTopic(0.849))
    }

    @Test
    fun `a topic is a short generic title on one line`() {
        assertEquals("Leave for blood donation", Gaps.topicTitle("  \"Leave for blood donation.\"\nExtra line"))
        assertEquals(Gaps.MAX_TITLE_LENGTH, Gaps.topicTitle("x".repeat(200)).length)
    }
}
