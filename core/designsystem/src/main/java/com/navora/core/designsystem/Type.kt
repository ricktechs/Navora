package com.navora.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Barlow = FontFamily(
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontFamily = Barlow,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

internal val NavoraTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Barlow),
        displayMedium = displayMedium.copy(fontFamily = Barlow),
        displaySmall = displaySmall.copy(fontFamily = Barlow),
        headlineLarge = headlineLarge.copy(fontFamily = Barlow),
        headlineMedium = headlineMedium.copy(fontFamily = Barlow),
        headlineSmall = style(24, 30, FontWeight.SemiBold),
        titleLarge = style(22, 27, FontWeight.SemiBold),
        titleMedium = style(18, 23, FontWeight.SemiBold),
        titleSmall = style(16, 20, FontWeight.SemiBold),
        bodyLarge = style(18, 24, FontWeight.Medium),
        bodyMedium = style(16, 21, FontWeight.Medium),
        bodySmall = style(14, 18, FontWeight.Medium),
        labelLarge = style(16, 20, FontWeight.SemiBold),
        labelMedium = style(14, 18, FontWeight.SemiBold),
        labelSmall = style(13, 16, FontWeight.SemiBold),
    )
}
