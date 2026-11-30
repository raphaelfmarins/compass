package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.situation.ClarifyField
import ai.voxa.compass.domain.situation.SituationContext
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SituationLocationTest {
    private val home = HomeLocation("BR-SP")
    private val countries = setOf("BR", "FR", "US")

    private fun resolve(reading: Reading, known: SituationContext = SituationContext(), home: HomeLocation? = this.home, countries: Set<String> = this.countries) =
        SituationLocation.resolve(reading, known, home, countries, Language.PT_BR)

    @Test
    fun `the place the manager names wins`() {
        assertEquals(LocationResolution.Known("FR", "FR-ARA"), resolve(Reading(country = "FR", location = "FR-ARA"), SituationContext(country = "BR")))
    }

    @Test
    fun `then what the conversation already established`() {
        assertEquals(LocationResolution.Known("US", "US-TX"), resolve(Reading(elsewhere = true), SituationContext(country = "US", location = "US-TX")))
    }

    @Test
    fun `then the manager's home location`() {
        assertEquals(LocationResolution.Known("BR", "BR-SP"), resolve(Reading()))
    }

    @Test
    fun `asks only when the person works elsewhere, unnamed, and several countries have a policy`() {
        val ask = assertIs<LocationResolution.Ask>(resolve(Reading(elsewhere = true)))

        assertEquals(ClarifyField.LOCATION, ask.clarify.field)
        assertEquals("Em que país essa pessoa trabalha?", ask.clarify.question)
        assertEquals(listOf("Brasil", "França", "Estados Unidos"), ask.clarify.options.map { it.label })
        assertEquals(listOf("BR", "FR", "US"), ask.clarify.options.map { it.value })
        assertEquals(LocationResolution.Known("FR", null), resolve(Reading(elsewhere = true), countries = setOf("FR")))
    }

    /** Possible for someone who is both Admin and Manager: Compass never assumes a place it was not told. */
    @Nested
    inner class WithoutHomeLocation {
        @Test
        fun `asks when several countries have a policy and the place is unnamed, even for the manager's own team`() {
            assertIs<LocationResolution.Ask>(resolve(Reading(), home = null))
            assertIs<LocationResolution.Ask>(resolve(Reading(elsewhere = true), home = null))
        }

        @Test
        fun `answers when the manager names the place or the conversation established it`() {
            assertEquals(LocationResolution.Known("FR", null), resolve(Reading(country = "FR"), home = null))
            assertEquals(LocationResolution.Known("US", "US-TX"), resolve(Reading(), SituationContext(country = "US", location = "US-TX"), home = null))
        }

        @Test
        fun `answers when the place cannot change the answer, without assuming a location`() {
            assertEquals(LocationResolution.Known("BR", null), resolve(Reading(), home = null, countries = setOf("BR")))
            assertEquals(LocationResolution.Unknown, resolve(Reading(), home = null, countries = emptySet()))
        }
    }

    @Test
    fun `without any published policy the answer cannot change, so the home location is used`() {
        assertEquals(LocationResolution.Known("BR", "BR-SP"), resolve(Reading(elsewhere = true), countries = emptySet()))
    }

    @Test
    fun `a single policy country answers, keeping the home location only when it is in that country`() {
        assertEquals(LocationResolution.Known("BR", "BR-SP"), resolve(Reading(), countries = setOf("BR")))
    }

    @Test
    fun `elsewhere counts only with the manager's own words`() {
        val guessed = Reading(elsewhere = true, elsewhereWords = "abroad")
        assertEquals(false, guessed.checkedAgainst("Someone on my team wants to work on Sunday").elsewhere)
        assertEquals(false, Reading(elsewhere = true).checkedAgainst("Someone abroad").elsewhere)
        assertEquals(true, guessed.checkedAgainst("A colleague ABROAD asks for leave").elsewhere)
        assertEquals(Reading(), Reading().checkedAgainst("Hello"))
        assertEquals(false, Reading(elsewhere = true, elsewhereWords = "on my team").checkedAgainst("Someone on my team").elsewhere)
        assertEquals(true, Reading(elsewhere = true, elsewhereWords = "em outro país").checkedAgainst("Alguém em outro país").elsewhere)
    }

    @Test
    fun `ignores unsupported countries and invalid locations from the model`() {
        assertEquals(SituationContext(), Reading(country = "DE", location = "DE-BE").context)
        assertEquals(SituationContext(country = "FR"), Reading(country = "FR", location = "BR-SP").context)
        assertEquals(SituationContext(country = "FR"), Reading(country = "FR", location = "FR-XXX").context)
        assertEquals("Brasil", countryName("BR", Language.PT_BR))
        assertEquals("DE", countryName("DE", Language.EN_US))
    }
}
