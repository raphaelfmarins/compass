package ai.voxa.compass.domain.access

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

class LanguageTest {
    @Test
    fun `resolves supported language tags`() {
        assertEquals(Language.EN_US, Language.fromTag("en-US"))
        assertEquals(Language.PT_BR, Language.fromTag("pt-BR"))
        assertEquals(Language.FR_FR, Language.fromTag("fr-FR"))
    }

    @Test
    fun `rejects unsupported language tags`() {
        assertThrows<IllegalArgumentException> { Language.fromTag("es-ES") }
    }
}
