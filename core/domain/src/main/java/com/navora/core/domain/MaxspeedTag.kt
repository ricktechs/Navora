package com.navora.core.domain

import kotlin.math.roundToInt

/** Interpretation of a raw OpenStreetMap `maxspeed` value. Anything not understood stays unknown. */
sealed interface MaxspeedTag {
    data class Explicit(val kmh: Int) : MaxspeedTag

    /** A reference to a legal default such as `KE:urban`. It carries no number until a rule is documented. */
    data class LegalDefault(val code: String) : MaxspeedTag

    data class Unrecognised(val raw: String) : MaxspeedTag

    companion object {
        private const val KMH_PER_MPH = 1.609344
        private val numeric = Regex("""(\d{1,3})\s*(km/h|kmh|kph|mph)?""")
        private val legalDefault = Regex("""[A-Z]{2}:[a-z_]+""")

        fun parse(raw: String): MaxspeedTag {
            val value = raw.trim()
            if (legalDefault.matches(value)) return LegalDefault(value)

            val match = numeric.matchEntire(value) ?: return Unrecognised(raw)
            val number = match.groupValues[1].toInt()
            if (number == 0) return Unrecognised(raw)
            val kmh = if (match.groupValues[2] == "mph") (number * KMH_PER_MPH).roundToInt() else number
            return Explicit(kmh)
        }
    }
}
