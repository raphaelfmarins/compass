package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.HomeLocation

/** The location Admin previews a country at, from the company's own data. */
object SampleLocation {
    /**
     * The subdivision of [country] that most of the policy's [ruleTexts] name (whole words, as written), so the
     * preview asks where the policy applies; else where most of the company's managers in [country] are ([homes]);
     * else the country's first subdivision by name.
     */
    fun choose(country: String, ruleTexts: List<String>, homes: List<HomeLocation>): HomeLocation =
        named(country, ruleTexts) ?: mostCommon(country, homes) ?: HomeLocation.all().getValue(country).first()

    private fun named(country: String, texts: List<String>): HomeLocation? =
        HomeLocation.all().getValue(country)
            .associateWith { location -> nameMatcher(location.name).let { name -> texts.count { name.containsMatchIn(it) } } }
            .filterValues { it > 0 }
            .maxByOrNull { it.value }?.key

    private fun mostCommon(country: String, homes: List<HomeLocation>): HomeLocation? =
        homes.filter { it.country == country }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    private fun nameMatcher(name: String) = Regex("""(?<!\p{L})${Regex.escape(name)}(?!\p{L})""")
}
