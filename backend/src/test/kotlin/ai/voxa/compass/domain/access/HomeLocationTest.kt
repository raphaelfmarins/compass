package ai.voxa.compass.domain.access

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.assertEquals

class HomeLocationTest {
    @ParameterizedTest
    @ValueSource(strings = ["BR-SP", "FR-ARA", "US-TX", "FR-20R", "US-DC"])
    fun `accepts supported ISO 3166-2 subdivisions`(code: String) {
        assertEquals(code, HomeLocation(code).code)
    }

    @Test
    fun `exposes the country`() {
        assertEquals("FR", HomeLocation("FR-IDF").country)
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "SP", "br-sp", "BR_SP", "BRA-SP", "BR-SPXX"])
    fun `rejects malformed codes`(code: String) {
        assertThrows<IllegalArgumentException> { HomeLocation(code) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["DE-BY", "BR-XX", "US-ZZ"])
    fun `rejects unsupported countries and unknown subdivisions`(code: String) {
        assertThrows<IllegalArgumentException> { HomeLocation(code) }
    }
}
