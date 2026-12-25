package com.navora.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MaxspeedTagTest {
    @Test
    fun `plain and unit-suffixed numbers are km per hour`() {
        listOf("50", " 50 ", "50 km/h", "50kph").forEach {
            assertEquals(it, MaxspeedTag.Explicit(50), MaxspeedTag.parse(it))
        }
    }

    @Test
    fun `mph is converted`() {
        assertEquals(MaxspeedTag.Explicit(48), MaxspeedTag.parse("30 mph"))
    }

    @Test
    fun `legal defaults are kept as codes and never given a number`() {
        assertEquals(MaxspeedTag.LegalDefault("KE:urban"), MaxspeedTag.parse("KE:urban"))
    }

    @Test
    fun `values that are not a single limit stay unrecognised`() {
        listOf("", "0", "none", "signals", "50;80", "50-80", "5000", "-50").forEach {
            assertEquals(MaxspeedTag.Unrecognised(it), MaxspeedTag.parse(it))
        }
    }
}
