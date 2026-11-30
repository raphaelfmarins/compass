package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.insights.Category
import ai.voxa.compass.domain.situation.Clarify
import ai.voxa.compass.domain.situation.ClarifyField
import ai.voxa.compass.domain.situation.ClarifyOption
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.domain.situation.SmallTalk

/**
 * What the first model step reads from the conversation. [country] and [location] are set only when the manager
 * said where the person works; [elsewhere] means somewhere other than the manager's own location, not named.
 */
data class Reading(
    /** The question restated in policy terms, without names; embedded for retrieval. */
    val summary: String? = null,
    val title: String? = null,
    val people: List<String> = emptyList(),
    val person: String? = null,
    val country: String? = null,
    val location: String? = null,
    val elsewhere: Boolean = false,
    /** The manager's own words that say the person works elsewhere; [elsewhere] counts only with them. */
    val elsewhereWords: String? = null,
    val contractType: String? = null,
    val agreement: String? = null,
    val category: Category = Category.OTHER,
    val sensitive: Boolean = false,
    /** Set when the latest message is not a situation (thanks, a greeting); null otherwise. */
    val smallTalk: SmallTalk? = null,
) {
    /**
     * The small talk to reply to [latestMessage] with, or null to answer it as a situation, whatever the reading says,
     * when it is an acknowledgement that asks something ("Thanks! And for 20 days?") or a greeting or other message
     * read as sensitive ("Hi, Ana says she was harassed"). Thanks in a sensitive conversation stay an acknowledgement,
     * since sensitivity is read from the whole conversation.
     */
    fun smallTalkIn(latestMessage: String): SmallTalk? = smallTalk?.takeUnless {
        if (it == SmallTalk.ACKNOWLEDGEMENT) QUESTION_MARK.containsMatchIn(latestMessage) else sensitive
    }

    val context: SituationContext
        get() = SituationContext(
            person = person,
            country = country?.takeIf { it in COUNTRY_NAMES },
            location = location?.takeIf { country != null && it.startsWith("$country-") && isValidLocation(it) },
            contractType = contractType,
            agreement = agreement,
        )

    private fun isValidLocation(code: String) = runCatching { HomeLocation(code) }.isSuccess

    /**
     * Keeps [elsewhere] only when its words are in what the manager wrote and say another place (in the answer
     * languages), so a guess never triggers a question.
     */
    fun checkedAgainst(managerText: String): Reading {
        val words = elsewhereWords?.trim()?.takeIf { it.length >= MIN_WORDS_LENGTH }
        val said = words != null && managerText.contains(words, ignoreCase = true) &&
            OTHER_PLACE.containsMatchIn(words)
        return if (elsewhere && !said) copy(elsewhere = false) else this
    }

    private companion object {
        const val MIN_WORDS_LENGTH = 4
        val QUESTION_MARK = Regex("[?¿？]")
        val OTHER_PLACE = Regex(
            "(?i)another|other|abroad|elsewhere|different|outr[oa]s?|exterior|fora|autres?|ailleurs|étranger",
        )
    }
}

/** Where the situation happens: known, or to be asked. */
sealed interface LocationResolution {
    data class Known(val country: String, val location: String?) : LocationResolution

    data class Ask(val clarify: Clarify) : LocationResolution

    /** No place known, and none would change the answer (no published policy anywhere). */
    data object Unknown : LocationResolution
}

/**
 * Resolves the situation's country: what the manager said, else what the conversation already established, else the
 * manager's home location. Asks only when the person works somewhere else (or the manager has no home location),
 * unnamed, and more than one country has a policy (otherwise the answer cannot change; with no policy at all, the
 * home location is kept for Insights, and without one the place stays unknown). Never assumes a place.
 */
object SituationLocation {
    fun resolve(
        reading: Reading,
        known: SituationContext,
        home: HomeLocation?,
        policyCountries: Set<String>,
        language: Language,
    ): LocationResolution {
        val said = reading.context
        said.country?.let { return LocationResolution.Known(it, said.location) }
        known.country?.let { return LocationResolution.Known(it, known.location) }
        val single = policyCountries.singleOrNull()
        return when {
            single != null -> LocationResolution.Known(single, home?.code?.takeIf { it.startsWith("$single-") })
            (!reading.elsewhere || policyCountries.isEmpty()) && home != null -> LocationResolution.Known(home.country, home.code)
            policyCountries.isEmpty() -> LocationResolution.Unknown
            else -> LocationResolution.Ask(question(policyCountries, language))
        }
    }

    private fun question(countries: Set<String>, language: Language) = Clarify(
        field = ClarifyField.LOCATION,
        question = QUESTION.getValue(language),
        options = countries.sorted().map { ClarifyOption(countryName(it, language), it) },
    )

    private val QUESTION = mapOf(
        Language.EN_US to "Which country does this person work in?",
        Language.PT_BR to "Em que país essa pessoa trabalha?",
        Language.FR_FR to "Dans quel pays cette personne travaille-t-elle ?",
    )
}

/** Supported countries and their names in each answer language. */
val COUNTRY_NAMES: Map<String, Map<Language, String>> = mapOf(
    "BR" to mapOf(Language.EN_US to "Brazil", Language.PT_BR to "Brasil", Language.FR_FR to "Brésil"),
    "FR" to mapOf(Language.EN_US to "France", Language.PT_BR to "França", Language.FR_FR to "France"),
    "US" to mapOf(Language.EN_US to "United States", Language.PT_BR to "Estados Unidos", Language.FR_FR to "États-Unis"),
)

fun countryName(country: String, language: Language): String = COUNTRY_NAMES[country]?.get(language) ?: country
