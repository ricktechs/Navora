package com.navora.tools.datapack

import org.junit.Assert.assertEquals
import org.junit.Test

class SummariseTest {
    @Test
    fun `counts each kind and lists what was not understood`() {
        assertEquals(
            "explicit: 2\nlegal default, no number: 1\nunrecognised: 2\n  \"50;80\": 2\n",
            summarise(sequenceOf("50", "80", "KE:urban", "50;80", "50;80")),
        )
    }
}
