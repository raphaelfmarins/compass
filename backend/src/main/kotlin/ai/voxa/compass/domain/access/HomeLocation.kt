package ai.voxa.compass.domain.access

/** An ISO 3166-2 subdivision code (e.g. BR-SP) in a supported country. */
data class HomeLocation(val code: String) {
    init {
        require(FORMAT.matches(code)) { "Invalid ISO 3166-2 code $code" }
        val subdivisions = requireNotNull(SUBDIVISIONS[country]) { "Unsupported country $country" }
        require(code.substringAfter('-') in subdivisions) { "Unknown subdivision $code" }
    }

    val country: String get() = code.substringBefore('-')

    /** The subdivision's name as used in its country, e.g. "São Paulo". */
    val name: String get() = SUBDIVISIONS.getValue(country).getValue(code.substringAfter('-'))

    companion object {
        private val FORMAT = Regex("^[A-Z]{2}-[A-Z0-9]{1,3}$")

        /** Supported countries and their subdivisions (ISO 3166-2 suffix to name), for Welcome and Preferences. */
        val SUBDIVISIONS: Map<String, Map<String, String>> = mapOf(
            "BR" to mapOf(
                "AC" to "Acre", "AL" to "Alagoas", "AP" to "Amapá", "AM" to "Amazonas", "BA" to "Bahia", "CE" to "Ceará",
                "DF" to "Distrito Federal", "ES" to "Espírito Santo", "GO" to "Goiás", "MA" to "Maranhão", "MT" to "Mato Grosso",
                "MS" to "Mato Grosso do Sul", "MG" to "Minas Gerais", "PA" to "Pará", "PB" to "Paraíba", "PR" to "Paraná",
                "PE" to "Pernambuco", "PI" to "Piauí", "RJ" to "Rio de Janeiro", "RN" to "Rio Grande do Norte",
                "RS" to "Rio Grande do Sul", "RO" to "Rondônia", "RR" to "Roraima", "SC" to "Santa Catarina", "SP" to "São Paulo",
                "SE" to "Sergipe", "TO" to "Tocantins",
            ),
            "FR" to mapOf(
                "ARA" to "Auvergne-Rhône-Alpes", "BFC" to "Bourgogne-Franche-Comté", "BRE" to "Bretagne", "CVL" to "Centre-Val de Loire",
                "20R" to "Corse", "GES" to "Grand Est", "HDF" to "Hauts-de-France", "IDF" to "Île-de-France", "NOR" to "Normandie",
                "NAQ" to "Nouvelle-Aquitaine", "OCC" to "Occitanie", "PDL" to "Pays de la Loire", "PAC" to "Provence-Alpes-Côte d'Azur",
            ),
            "US" to mapOf(
                "AL" to "Alabama", "AK" to "Alaska", "AZ" to "Arizona", "AR" to "Arkansas", "CA" to "California", "CO" to "Colorado",
                "CT" to "Connecticut", "DE" to "Delaware", "DC" to "District of Columbia", "FL" to "Florida", "GA" to "Georgia",
                "HI" to "Hawaii", "ID" to "Idaho", "IL" to "Illinois", "IN" to "Indiana", "IA" to "Iowa", "KS" to "Kansas",
                "KY" to "Kentucky", "LA" to "Louisiana", "ME" to "Maine", "MD" to "Maryland", "MA" to "Massachusetts",
                "MI" to "Michigan", "MN" to "Minnesota", "MS" to "Mississippi", "MO" to "Missouri", "MT" to "Montana",
                "NE" to "Nebraska", "NV" to "Nevada", "NH" to "New Hampshire", "NJ" to "New Jersey", "NM" to "New Mexico",
                "NY" to "New York", "NC" to "North Carolina", "ND" to "North Dakota", "OH" to "Ohio", "OK" to "Oklahoma",
                "OR" to "Oregon", "PA" to "Pennsylvania", "RI" to "Rhode Island", "SC" to "South Carolina", "SD" to "South Dakota",
                "TN" to "Tennessee", "TX" to "Texas", "UT" to "Utah", "VT" to "Vermont", "VA" to "Virginia", "WA" to "Washington",
                "WV" to "West Virginia", "WI" to "Wisconsin", "WY" to "Wyoming",
            ),
        )

        /** Every supported location, by country. */
        fun all(): Map<String, List<HomeLocation>> =
            SUBDIVISIONS.mapValues { (country, subdivisions) -> subdivisions.keys.map { HomeLocation("$country-$it") } }
    }
}
