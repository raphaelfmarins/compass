package ai.voxa.compass.domain.assist

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SourceViewTest {
    private val text = """
        Synthetic document.

        # Férias, Brasil

        ## 3. Concessão e fracionamento

        Regras gerais.

        3.1 As férias serão concedidas nos 12 meses seguintes.

        3.2 As férias poderão ser usufruídas em até três períodos.

        Um deles com pelo menos 14 dias.

        ## 4. Pagamento

        4.1 O pagamento será efetuado até dois dias antes.
    """.trimIndent()

    @Test
    fun `splits headings and numbered clauses and marks the cited clause`() {
        val parts = SourceView.parts(text, "§3.2")

        assertEquals(listOf(null, "3. Concessão e fracionamento", "3.1", "3.2", "4. Pagamento", "4.1"), parts.map { it.title })
        assertEquals(listOf("3.2"), parts.filter { it.cited }.map { it.title })
        assertEquals("As férias poderão ser usufruídas em até três períodos.\n\nUm deles com pelo menos 14 dias.", parts[3].text)
        assertEquals("Regras gerais.", parts[1].text)
    }

    @Test
    fun `a section number or title marks its heading`() {
        assertEquals(listOf("4. Pagamento"), SourceView.parts(text, "4").filter { it.cited }.map { it.title })
        assertEquals(listOf("4. Pagamento"), SourceView.parts(text, "4. Pagamento").filter { it.cited }.map { it.title })
    }

    @Test
    fun `nothing is marked without a matching section`() {
        assertEquals(0, SourceView.parts(text, "9.9").count { it.cited })
        assertEquals(0, SourceView.parts(text, null).count { it.cited })
        assertEquals(0, SourceView.parts(text, " ").count { it.cited })
    }
}
