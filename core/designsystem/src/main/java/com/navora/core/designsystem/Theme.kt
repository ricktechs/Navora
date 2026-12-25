package com.navora.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

private fun NavoraColors.toMaterial(night: Boolean) =
    (if (night) darkColorScheme() else lightColorScheme()).copy(
        primary = accent,
        onPrimary = onAccent,
        secondaryContainer = surfaceHigh,
        onSecondaryContainer = text,
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceHigh,
        onSurfaceVariant = textMuted,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHigh,
        outline = textMuted,
        outlineVariant = surfaceHigh,
        error = over,
    )

private val NavoraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/** Night is the default driving appearance, whatever the phone's own setting. */
@Composable
fun NavoraTheme(night: Boolean = true, content: @Composable () -> Unit) {
    val colors = if (night) NightColors else DayColors
    CompositionLocalProvider(LocalNavoraColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toMaterial(night),
            typography = NavoraTypography,
            shapes = NavoraShapes,
            content = content,
        )
    }
}
