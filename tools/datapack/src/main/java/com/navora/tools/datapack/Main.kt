package com.navora.tools.datapack

import com.navora.core.domain.MaxspeedTag

/** Summarises raw `maxspeed` values, one per input line. The Phase 3 importer builds on this. */
fun main() {
    print(summarise(generateSequence(::readLine)))
}

internal fun summarise(values: Sequence<String>): String {
    var explicit = 0
    var legalDefault = 0
    val unrecognised = sortedMapOf<String, Int>()
    values.forEach { raw ->
        when (MaxspeedTag.parse(raw)) {
            is MaxspeedTag.Explicit -> explicit++
            is MaxspeedTag.LegalDefault -> legalDefault++
            is MaxspeedTag.Unrecognised -> unrecognised.merge(raw, 1, Int::plus)
        }
    }
    return buildString {
        appendLine("explicit: $explicit")
        appendLine("legal default, no number: $legalDefault")
        appendLine("unrecognised: ${unrecognised.values.sum()}")
        unrecognised.forEach { (raw, count) -> appendLine("  \"$raw\": $count") }
    }
}
