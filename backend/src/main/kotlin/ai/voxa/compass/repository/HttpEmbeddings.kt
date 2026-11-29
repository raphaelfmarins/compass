package ai.voxa.compass.repository

import ai.voxa.compass.service.Embeddings
import java.net.http.HttpClient
import java.time.Duration
import org.springframework.http.client.BufferingClientHttpRequestFactory
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

/** Client of the internal embeddings service (`embeddings/`, voyage-4-nano), reached only from api and workers. */
class HttpEmbeddings(private val client: RestClient) : Embeddings {
    override fun documents(texts: List<String>): List<FloatArray> =
        texts.chunked(MAX_INPUTS).flatMap { embed(it, DOCUMENT) }

    override fun query(text: String): FloatArray = embed(listOf(text), QUERY).single()

    private fun embed(inputs: List<String>, type: String): List<FloatArray> {
        val response = client.post()
            .uri("/embed")
            .body(Request(inputs.map { it.take(MAX_CHARS) }, type))
            .retrieve()
            .body<Response>()
        val embeddings = checkNotNull(response?.embeddings) { "The embeddings service returned no embeddings" }
        check(embeddings.size == inputs.size && embeddings.all { it.size == DIMENSIONS }) { "Unexpected embeddings" }
        return embeddings
    }

    data class Request(val inputs: List<String>, val type: String)

    data class Response(val embeddings: List<FloatArray> = emptyList())

    companion object {
        const val DIMENSIONS = 1024

        /**
         * A client for [url]. Requests are buffered so they carry a Content-Length: the service (Python http.server)
         * does not read chunked bodies.
         */
        fun create(url: String, timeout: Duration): HttpEmbeddings {
            val http = HttpClient.newBuilder().connectTimeout(timeout).build()
            val factory = JdkClientHttpRequestFactory(http).apply { setReadTimeout(timeout) }
            return HttpEmbeddings(RestClient.builder().baseUrl(url).requestFactory(BufferingClientHttpRequestFactory(factory)).build())
        }

        private const val MAX_INPUTS = 64
        private const val MAX_CHARS = 32_000
        private const val QUERY = "query"
        private const val DOCUMENT = "document"
    }
}
