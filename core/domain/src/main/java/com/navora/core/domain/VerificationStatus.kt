package com.navora.core.domain

/** How a speed-limit or camera record is known. Records never move up this scale without review. */
enum class VerificationStatus {
    OFFICIALLY_VERIFIED,
    SIGNAGE_VERIFIED,
    IMPORTED_OSM,
    INFERRED_FROM_RULE,
    COMMUNITY_REPORTED,
    CONFLICTING,
    UNKNOWN,
}
