package com.navora.core.domain

enum class TravelDirection {
    BOTH,

    /** From the first point of the road's shape to the last. */
    FORWARD,
    BACKWARD,
}

enum class VehicleType { ALL, CAR, MOTORCYCLE, PSV, GOODS, TRAILER }

/** One statement about a limit by one source. Records are never merged or dropped, only compared. */
data class LimitRecord(
    val sourceId: String,
    val direction: TravelDirection,
    val vehicle: VehicleType,
    /** Null when the source says something that is not a usable number, such as `80-110`. */
    val kmh: Int?,
    val verification: VerificationStatus,
)

/**
 * The limit to show for a car of type [vehicle] going [direction] (never [TravelDirection.BOTH]), or null when no record gives one.
 *
 * - Within one source, the record that names the vehicle or direction beats a general one.
 * - A limit someone recorded beats one worked out from a rule, which only describes the default.
 * - Community reports count only when there is nothing better, and never dispute a better source.
 * - If what remains disagrees, the result is [VerificationStatus.CONFLICTING] whichever source looks stronger,
 *   and carries the lowest value. The app shows that no limit is certain.
 */
fun resolveLimit(records: List<LimitRecord>, direction: TravelDirection, vehicle: VehicleType): SpeedLimit? {
    require(direction != TravelDirection.BOTH)
    val applicable = records.filter {
        it.kmh != null &&
            (it.direction == TravelDirection.BOTH || it.direction == direction) &&
            (it.vehicle == VehicleType.ALL || it.vehicle == vehicle)
    }
    val specific = applicable.groupBy { it.sourceId }.values.flatMap { ofSource ->
        val best = ofSource.maxOf { it.specificity }
        ofSource.filter { it.specificity == best }
    }
    val group = Strength.entries.firstNotNullOfOrNull { strength ->
        specific.filter { it.verification.strength == strength }.takeIf { it.isNotEmpty() }
    } ?: return null
    val lowest = group.minOf { checkNotNull(it.kmh) }
    val agreed = group.all { it.kmh == lowest } && group.none { it.verification == VerificationStatus.CONFLICTING }
    return SpeedLimit(lowest, if (agreed) group.minOf { it.verification } else VerificationStatus.CONFLICTING)
}

private val LimitRecord.specificity: Int
    get() = (if (vehicle != VehicleType.ALL) 2 else 0) + (if (direction != TravelDirection.BOTH) 1 else 0)

/** Strongest first. */
private enum class Strength { RECORDED, RULE, REPORT }

private val VerificationStatus.strength: Strength?
    get() = when (this) {
        VerificationStatus.OFFICIALLY_VERIFIED,
        VerificationStatus.SIGNAGE_VERIFIED,
        VerificationStatus.IMPORTED_OSM,
        VerificationStatus.CONFLICTING,
        -> Strength.RECORDED

        VerificationStatus.INFERRED_FROM_RULE -> Strength.RULE
        VerificationStatus.COMMUNITY_REPORTED -> Strength.REPORT
        VerificationStatus.UNKNOWN -> null
    }
