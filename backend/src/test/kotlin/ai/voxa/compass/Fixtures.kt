package ai.voxa.compass

import java.io.File

/** Synthetic policy documents of the fictional customer Varanda (evals/fixtures/varanda). */
object Fixtures {
    private val POLICIES = File("../evals/fixtures/varanda/policies")

    fun policy(name: String): String = File(POLICIES, name).readText()
}
