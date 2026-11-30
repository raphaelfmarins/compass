package ai.voxa.compass.domain.assist

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.assertEquals

class InternalRefsTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "You can approve it (R1).|You can approve it.",
            "You can approve it [R1, R4].|You can approve it.",
            "You can approve it (R2 and R3), then tell HR.|You can approve it, then tell HR.",
            "You can approve it (see R12).|You can approve it.",
            "You can approve it (rules R2/R3).|You can approve it.",
            "Under R2, you can approve it.|You can approve it.",
            "Per R5 and R6 you can approve it.|You can approve it.",
            "You can approve it per R1.|You can approve it.",
            "You can approve it, as R3 allows.|You can approve it, as allows.",
            "R3: one block must be at least 14 days.|One block must be at least 14 days.",
            "Você pode aprovar (R1, R2).|Você pode aprovar.",
            "Selon R4, vous pouvez accepter.|Vous pouvez accepter.",
            "Conforme a regra R7, você pode aprovar.|Você pode aprovar.",
        ],
    )
    fun `removes internal rule references from manager-facing text`(text: String, expected: String) {
        assertEquals(expected, InternalRefs.strip(text))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "The manager must not investigate alone (see POL-12).|The manager must not investigate alone.",
            "Escalate within 24 hours (POL-12 §3.1).|Escalate within 24 hours.",
            "Per POL-03 §3.2, one block must be at least 14 days.|One block must be at least 14 days.",
            "Siga o prazo (conforme POL-06 e POL-08).|Siga o prazo.",
            "Consultez la politique (voir DOC-7).|Consultez la politique.",
            "Follow POL-12 and R2 here (see POL-12, R2).|Follow here.",
        ],
    )
    fun `removes internal document ids from manager-facing text`(text: String, expected: String) {
        assertEquals(expected, InternalRefs.strip(text))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "See §3.2 and Cl. 12.",
            "Ask for the CID-10 code only if the employee agrees; NR-7 and COVID-19 rules apply.",
            "Use form HR-12 from the portal.",
            "The bonus is R$ 1.200, paid in R$1200 instalments.",
            "Use form HR12 or the R2D2 robot.",
            "Section 4.1 (b) applies; rule 3 too.",
            "Ask Rita on the people team.",
        ],
    )
    fun `leaves legitimate text untouched`(text: String) {
        assertEquals(text, InternalRefs.strip(text))
    }
}
