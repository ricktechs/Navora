package com.navora.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun `text and status colours stay readable on every surface`() {
        mapOf("night" to NightColors, "day" to DayColors).forEach { (theme, c) ->
            val pairs = listOf(c.background, c.surface, c.surfaceHigh).flatMap { surface ->
                listOf(c.text, c.textMuted, c.accent, c.within, c.near, c.over, c.unknown).map { it to surface }
            } + listOf(c.onAccent to c.accent, c.background to c.over)
            pairs.forEach { (front, back) ->
                assertTrue("$theme $front on $back = ${contrast(front, back)}", contrast(front, back) >= 4.5f)
            }
        }
    }
}
