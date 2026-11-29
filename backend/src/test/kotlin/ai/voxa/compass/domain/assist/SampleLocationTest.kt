package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.HomeLocation
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SampleLocationTest {
    private val rio = HomeLocation("BR-RJ")

    @Test
    fun `the subdivision the policy names most wins over where managers are`() {
        val texts = listOf(
            "Na cidade de São Paulo, o trabalho aos domingos segue a Convenção.",
            "Lojas de São Paulo publicam a escala com 10 dias.",
            "No Rio de Janeiro, consulte o RH.",
        )

        assertEquals(HomeLocation("BR-SP"), SampleLocation.choose("BR", texts, listOf(rio, rio, rio)))
    }

    @Test
    fun `names count as whole words, case-sensitive, and only the country's own`() {
        val texts = listOf("Employees in Arkansas or kansas follow state law.", "Comme à Paris (Île-de-France)...")

        assertEquals(HomeLocation("US-AR"), SampleLocation.choose("US", texts, emptyList()))
        assertEquals(HomeLocation("FR-IDF"), SampleLocation.choose("FR", texts, emptyList()))
    }

    @Test
    fun `without a named subdivision, where most of the country's managers are`() {
        val homes = listOf(rio, HomeLocation("BR-SP"), rio, HomeLocation("US-TX"), HomeLocation("US-TX"), HomeLocation("US-TX"))

        assertEquals(rio, SampleLocation.choose("BR", listOf("Férias de 30 dias."), homes))
    }

    @Test
    fun `without either, the country's first subdivision by name`() {
        assertEquals(HomeLocation("FR-ARA"), SampleLocation.choose("FR", listOf("Les congés payés..."), emptyList()))
        assertEquals(HomeLocation("BR-AC"), SampleLocation.choose("BR", emptyList(), listOf(HomeLocation("US-TX"))))
    }
}
