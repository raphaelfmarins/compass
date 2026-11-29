package ai.voxa.compass.domain.policy

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextLanguageTest {
    @Test
    fun `tells English, Portuguese and French policy text apart`() {
        assertEquals("pt", TextLanguage.detect("As férias poderão ser usufruídas em até três períodos, um deles com 14 dias."))
        assertEquals("fr", TextLanguage.detect("Le salarié a droit à 25 jours ouvrés de congés payés par an."))
        assertEquals("en", TextLanguage.detect("The employee must request time off 14 days in advance."))
    }

    @Test
    fun `short or unclear text has no language`() {
        assertNull(TextLanguage.detect("CLT"))
        assertNull(TextLanguage.detect(""))
        assertNull(TextLanguage.detect("de de the the"))
    }

    @Test
    fun `a text is foreign to a language when it is written in another one`() {
        val portuguese = "As férias poderão ser usufruídas em até três períodos, um deles com 14 dias."
        assertEquals("pt", TextLanguage.foreignTo(portuguese, Language.EN_US))
        assertEquals("pt", TextLanguage.foreignTo(portuguese, Language.FR_FR))
        assertNull(TextLanguage.foreignTo(portuguese, Language.PT_BR))
        assertNull(TextLanguage.foreignTo("CLT", Language.EN_US))
    }

    @Test
    fun `every supported location has a name`() {
        assertEquals("São Paulo", HomeLocation("BR-SP").name)
        assertEquals("Auvergne-Rhône-Alpes", HomeLocation("FR-ARA").name)
        assertEquals(mapOf("BR" to 27, "FR" to 13, "US" to 51), HomeLocation.all().mapValues { it.value.size })
    }
}
