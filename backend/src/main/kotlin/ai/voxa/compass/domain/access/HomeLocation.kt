package ai.voxa.compass.domain.access

/** An ISO 3166-2 subdivision code (e.g. BR-SP) in a supported country. */
data class HomeLocation(val code: String) {
    init {
        require(FORMAT.matches(code)) { "Invalid ISO 3166-2 code $code" }
        val subdivisions = requireNotNull(SUPPORTED[country]) { "Unsupported country $country" }
        require(code.substringAfter('-') in subdivisions) { "Unknown subdivision $code" }
    }

    val country: String get() = code.substringBefore('-')

    private companion object {
        val FORMAT = Regex("^[A-Z]{2}-[A-Z0-9]{1,3}$")

        val SUPPORTED: Map<String, Set<String>> = mapOf(
            "BR" to setOf(
                "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA", "MT", "MS", "MG", "PA",
                "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO",
            ),
            "FR" to setOf(
                "ARA", "BFC", "BRE", "CVL", "20R", "GES", "HDF", "IDF", "NOR", "NAQ", "OCC", "PDL", "PAC",
            ),
            "US" to setOf(
                "AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "DC", "FL", "GA", "HI", "ID", "IL", "IN",
                "IA", "KS", "KY", "LA", "ME", "MD", "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH",
                "NJ", "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC", "SD", "TN", "TX", "UT",
                "VT", "VA", "WA", "WV", "WI", "WY",
            ),
        )
    }
}
