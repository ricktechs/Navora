package com.navora.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class NavoraColors(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    /** Status colours always appear with text or an icon, never alone. */
    val within: Color,
    val near: Color,
    val over: Color,
    val unknown: Color,
)

val NightColors = NavoraColors(
    background = Color(0xFF07090C),
    surface = Color(0xFF10151B),
    surfaceHigh = Color(0xFF1C242D),
    text = Color(0xFFF2F5F8),
    textMuted = Color(0xFFA3AFBB),
    accent = Color(0xFF5CC8FF),
    onAccent = Color(0xFF00202F),
    within = Color(0xFF3DD68C),
    near = Color(0xFFFFB938),
    over = Color(0xFFFF6B63),
    unknown = Color(0xFF97A4B1),
)

val DayColors = NavoraColors(
    background = Color(0xFFF3F5F7),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE6EBEF),
    text = Color(0xFF0B1014),
    textMuted = Color(0xFF4A5662),
    accent = Color(0xFF00619C),
    onAccent = Color(0xFFFFFFFF),
    within = Color(0xFF08693B),
    near = Color(0xFF7F4C00),
    over = Color(0xFFB71F17),
    unknown = Color(0xFF4F5B66),
)

val LocalNavoraColors = staticCompositionLocalOf { NightColors }
