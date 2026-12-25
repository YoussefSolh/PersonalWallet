package com.youssefsolh.personalwallet.domain.pdf

/** The size of a page in points, of which an inch has 72. */
enum class Paper(val width: Int, val height: Int) {
    A4(595, 842),
    LETTER(612, 792);

    companion object {
        /** The countries that print on Letter, from the Unicode Consortium's data about regions. All others use A4. */
        private val LETTER_COUNTRIES =
            setOf("BZ", "CA", "CL", "CO", "CR", "GT", "MX", "NI", "PA", "PH", "PR", "SV", "US", "VE")

        /** [country] is a two-letter code, or empty when it is not known. */
        fun of(country: String): Paper = if (country.uppercase() in LETTER_COUNTRIES) LETTER else A4
    }
}
