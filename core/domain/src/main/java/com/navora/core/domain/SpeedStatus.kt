package com.navora.core.domain

enum class SpeedStatus { WITHIN, NEAR, OVER, UNKNOWN }

/** How close to the limit the display turns amber. It never changes where the limit itself lies. */
data class SpeedThresholds(val nearMarginKmh: Int = 5) {
    init {
        require(nearMarginKmh >= 0)
    }
}

/** Whether the evidence is good enough to judge a driver's speed against this limit. */
val VerificationStatus.supportsJudgement: Boolean
    get() = when (this) {
        VerificationStatus.OFFICIALLY_VERIFIED,
        VerificationStatus.SIGNAGE_VERIFIED,
        VerificationStatus.IMPORTED_OSM,
        VerificationStatus.INFERRED_FROM_RULE,
        -> true

        VerificationStatus.COMMUNITY_REPORTED,
        VerificationStatus.CONFLICTING,
        VerificationStatus.UNKNOWN,
        -> false
    }

fun speedStatus(
    speedKmh: Int?,
    limit: SpeedLimit?,
    thresholds: SpeedThresholds = SpeedThresholds(),
): SpeedStatus = when {
    speedKmh == null || limit == null || !limit.verification.supportsJudgement -> SpeedStatus.UNKNOWN
    speedKmh > limit.kmh -> SpeedStatus.OVER
    speedKmh >= limit.kmh - thresholds.nearMarginKmh -> SpeedStatus.NEAR
    else -> SpeedStatus.WITHIN
}
