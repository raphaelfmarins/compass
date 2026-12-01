package compass

import compass.domain.access.HomeLocation
import compass.domain.access.Language
import compass.domain.assist.AnswerDraft
import compass.domain.assist.Reading
import compass.domain.insights.Category
import compass.domain.situation.Route
import compass.service.AnswerComposer
import compass.service.AnswerRequest
import compass.service.Embeddings
import compass.service.GapAdvice
import compass.service.GapText
import compass.service.GapAdvisor
import compass.service.GapTopicNamer
import compass.service.SituationReader
import compass.service.Translator
import compass.service.Turn
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.sqrt

/** Scriptable stand-ins for the model steps, so API tests run without Bedrock. */
class FakeModels : SituationReader, AnswerComposer, Translator, GapTopicNamer, GapAdvisor {
    var reading: (List<Turn>) -> Reading = { Reading(title = "Vacation in December", people = listOf("Marcos"), person = "Marcos") }
    var draft: (AnswerRequest) -> AnswerDraft = { request ->
        AnswerDraft(
            route = Route.SELF_SERVICE,
            verdict = "You can approve it.",
            why = "Marcos can take up to 30 days.",
            citedRefs = request.candidates.take(1).map { it.ref },
            nextSteps = listOf("Agree the dates with Marcos."),
        )
    }
    val answerRequests = CopyOnWriteArrayList<AnswerRequest>()
    var translation: (String, Language) -> String = { text, language -> "[${language.tag}] $text" }
    val translated = CopyOnWriteArrayList<String>()
    var topic: (List<String>) -> String = { "Leave for blood donation" }
    val topicQuestions = CopyOnWriteArrayList<List<String>>()

    override fun read(conversation: List<Turn>, language: Language, home: HomeLocation?) = reading(conversation)

    override fun compose(request: AnswerRequest): AnswerDraft = draft(request.also(answerRequests::add))

    override fun translate(text: String, language: Language) = translation(text.also(translated::add), language)

    override fun name(questions: List<String>, category: Category) = topic(questions.also(topicQuestions::add))

    override fun advise(topic: String, category: Category) = GapAdvice(
        GapText(topic, "No policy covers $topic.", "Managers ask HR every time.", "Add a rule on $topic."),
        GapText("[pt-BR] $topic", "[pt-BR] Nenhuma política cobre $topic.", "[pt-BR] Gestores perguntam ao RH.", "[pt-BR] Adicione uma regra."),
        GapText("[fr-FR] $topic", "[fr-FR] Aucune politique ne couvre $topic.", "[fr-FR] Les managers demandent aux RH.", "[fr-FR] Ajoutez une règle."),
    )

    fun reset() {
        reading = FakeModels().reading
        draft = FakeModels().draft
        answerRequests.clear()
        translation = FakeModels().translation
        translated.clear()
        topic = FakeModels().topic
        topicQuestions.clear()
    }
}

/** Deterministic 1024-dimension embeddings from word hashes: texts sharing words are similar. */
class FakeEmbeddings : Embeddings {
    var available = true

    override fun documents(texts: List<String>) = texts.map(::vector)

    override fun query(text: String): FloatArray = vector(text)

    private fun vector(text: String): FloatArray {
        check(available) { "Embeddings service down" }
        val vector = FloatArray(DIMENSIONS)
        text.lowercase().split(Regex("\\W+")).filter { it.isNotBlank() }.forEach { vector[Math.floorMod(it.hashCode(), DIMENSIONS)] += 1f }
        val norm = sqrt(vector.sumOf { (it * it).toDouble() }).toFloat().takeIf { it > 0 } ?: 1f
        return FloatArray(DIMENSIONS) { vector[it] / norm }
    }

    private companion object {
        const val DIMENSIONS = 1024
    }
}
