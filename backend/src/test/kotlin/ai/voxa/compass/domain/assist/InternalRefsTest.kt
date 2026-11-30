package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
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
        assertEquals(expected, InternalRefs.strip(text, Language.EN_US))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "EN_US|The manager must not investigate alone (see POL-12).|The manager must not investigate alone.",
            "EN_US|Escalate within 24 hours (POL-12 §3.1).|Escalate within 24 hours.",
            "EN_US|Per POL-03 §3.2, one block must be at least 14 days.|One block must be at least 14 days.",
            "EN_US|One block must be at least 14 days, see POL-03.|One block must be at least 14 days.",
            "PT_BR|Siga o prazo (conforme POL-06 e POL-08).|Siga o prazo.",
            "FR_FR|Consultez la politique (voir DOC-7).|Consultez la politique.",
            "EN_US|Your request falls under POL-03 (R2).|Your request falls.",
        ],
    )
    fun `removes internal document ids cited in brackets or after a lead-in`(language: Language, text: String, expected: String) {
        assertEquals(expected, InternalRefs.strip(text, language))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "EN_US|Follow POL-12 when in doubt.|Follow the policy when in doubt.",
            "EN_US|POL-12 says HR leads the case.|The policy says HR leads the case.",
            "PT_BR|Siga a POL-12 em caso de dúvida.|Siga a política em caso de dúvida.",
            "PT_BR|A POL-10 §2.2 manda o atestado ao RH.|A política manda o atestado ao RH.",
            "FR_FR|Appliquez la POL-07 au planning.|Appliquez la politique au planning.",
            "EN_US|Ask HR first. POL-12 says HR leads the case.|Ask HR first. The policy says HR leads the case.",
            "PT_BR|Fale com o RH. A POL-12 diz que o RH conduz o caso.|Fale com o RH. A política diz que o RH conduz o caso.",
            "PT_BR|Fale com o RH! POL-12 diz que o RH conduz o caso.|Fale com o RH! A política diz que o RH conduz o caso.",
            "FR_FR|Parlez aux RH. POL-12 dit que les RH mènent le cas.|Parlez aux RH. La politique dit que les RH mènent le cas.",
            "EN_US|Follow POL-06, POL-08 and POL-11 here.|Follow the policy here.",
            "PT_BR|Siga a POL-06 e POL-08 aqui.|Siga a política aqui.",
        ],
    )
    fun `names the policy in the answer language when a document id is part of the sentence`(language: Language, text: String, expected: String) {
        assertEquals(expected, InternalRefs.strip(text, language))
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
        assertEquals(text, InternalRefs.strip(text, Language.EN_US))
    }
}
