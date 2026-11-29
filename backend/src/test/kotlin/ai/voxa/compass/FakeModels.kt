package ai.voxa.compass

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.AnswerDraft
import ai.voxa.compass.domain.assist.Reading
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.service.AnswerComposer
import ai.voxa.compass.service.AnswerRequest
import ai.voxa.compass.service.Embeddings
import ai.voxa.compass.service.SituationReader
import ai.voxa.compass.service.Translator
import ai.voxa.compass.service.Turn
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.sqrt

/** Scriptable stand-ins for the model steps, so API tests run without Bedrock. */
class FakeModels : SituationReader, AnswerComposer, Translator {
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

    override fun read(conversation: List<Turn>, language: Language, home: HomeLocation?) = reading(conversation)

    override fun compose(request: AnswerRequest): AnswerDraft = draft(request.also(answerRequests::add))

    override fun translate(text: String, language: Language) = translation(text.also(translated::add), language)

    fun reset() {
        reading = FakeModels().reading
        draft = FakeModels().draft
        answerRequests.clear()
        translation = FakeModels().translation
        translated.clear()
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
