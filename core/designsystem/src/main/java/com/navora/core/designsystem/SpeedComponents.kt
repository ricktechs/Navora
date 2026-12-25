package com.navora.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.navora.core.domain.SpeedLimit
import com.navora.core.domain.SpeedStatus
import com.navora.core.domain.VerificationStatus
import com.navora.core.domain.supportsJudgement
import kotlin.math.min

private val SignRed = Color(0xFFD0161B)
private val SignWhite = Color(0xFFFFFFFF)
private val SignBlack = Color(0xFF0B0B0B)

private const val GAUGE_START = 135f
private const val GAUGE_SWEEP = 270f
private const val GAUGE_MAX_KMH = 160f

@Composable
fun SpeedStatus.color(): Color = with(LocalNavoraColors.current) {
    when (this@color) {
        SpeedStatus.WITHIN -> within
        SpeedStatus.NEAR -> near
        SpeedStatus.OVER -> over
        SpeedStatus.UNKNOWN -> unknown
    }
}

/** Digits sized by the layout, not the phone's text setting: they are already far larger than body text. */
@Composable
private fun digits(height: Dp) = TextStyle(
    fontFamily = Barlow,
    fontWeight = FontWeight.Bold,
    fontSize = with(LocalDensity.current) { height.toSp() },
    lineHeight = with(LocalDensity.current) { (height * 0.9f).toSp() },
    fontFeatureSettings = "tnum",
)

@Composable
fun SpeedReadout(speedKmh: Int?, digitHeight: Dp, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    val description = speedKmh?.let { stringResource(R.string.speed_description, it) }
        ?: stringResource(R.string.speed_unknown_description)
    Column(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            speedKmh?.toString() ?: "––",
            style = digits(digitHeight),
            color = if (speedKmh == null) colors.unknown else colors.text,
            maxLines = 1,
        )
        Text(stringResource(R.string.kmh), style = MaterialTheme.typography.titleMedium, color = colors.textMuted)
    }
}

/** Speed on a sweep, with a mark where the known limit lies. */
@Composable
fun SpeedGauge(speedKmh: Int?, limit: SpeedLimit?, status: SpeedStatus, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    val arc by animateColorAsState(status.color(), tween(300), label = "gauge colour")
    val fraction by animateFloatAsState(
        ((speedKmh ?: 0) / GAUGE_MAX_KMH).coerceIn(0f, 1f),
        tween(900, easing = LinearEasing),
        label = "gauge",
    )
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        Canvas(Modifier.size(side)) {
            val width = size.minDimension * 0.055f
            val inset = width
            val area = Size(size.width - 2 * inset, size.height - 2 * inset)
            val stroke = Stroke(width, cap = StrokeCap.Round)
            drawArc(colors.surfaceHigh, GAUGE_START, GAUGE_SWEEP, false, Offset(inset, inset), area, style = stroke)
            if (fraction > 0f) {
                drawArc(arc, GAUGE_START, GAUGE_SWEEP * fraction, false, Offset(inset, inset), area, style = stroke)
            }
            if (limit != null && limit.verification.supportsJudgement) {
                rotate(GAUGE_START + GAUGE_SWEEP * (limit.kmh / GAUGE_MAX_KMH).coerceAtMost(1f)) {
                    drawLine(
                        colors.text,
                        Offset(size.width - inset * 2.6f, center.y),
                        Offset(size.width - inset * 0.3f, center.y),
                        strokeWidth = width * 0.3f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        SpeedReadout(speedKmh, side * 0.4f)
    }
}

/** A road-sign roundel when the limit is usable, and a plainly different dashed one when it is not. */
@Composable
fun LimitSign(limit: SpeedLimit?, size: Dp, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    val usable = limit != null && limit.verification.supportsJudgement
    val number = limit?.takeIf { usable || it.verification == VerificationStatus.COMMUNITY_REPORTED }?.kmh
    val description = when {
        number == null -> stringResource(R.string.limit_unknown)
        usable -> stringResource(R.string.limit_description, number)
        else -> stringResource(R.string.limit_reported_description, number)
    }
    Box(
        modifier.size(size).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ring = this.size.minDimension * if (usable) 0.12f else 0.05f
            val radius = this.size.minDimension / 2 - ring / 2
            drawCircle(if (usable) SignWhite else colors.surfaceHigh, radius)
            val dash = ring * 2.2f
            drawCircle(
                if (usable) SignRed else colors.unknown,
                radius,
                style = Stroke(ring, pathEffect = if (usable) null else PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
            )
        }
        Text(
            number?.toString() ?: "?",
            style = digits(size * if ((number ?: 0) >= 100) 0.38f else 0.46f),
            color = if (usable) SignBlack else colors.text,
        )
    }
}

@Composable
fun limitSourceText(limit: SpeedLimit?): String = stringResource(
    when (limit?.verification) {
        VerificationStatus.OFFICIALLY_VERIFIED -> R.string.source_official
        VerificationStatus.SIGNAGE_VERIFIED -> R.string.source_signage
        VerificationStatus.IMPORTED_OSM -> R.string.source_osm
        VerificationStatus.INFERRED_FROM_RULE -> R.string.source_inferred
        VerificationStatus.COMMUNITY_REPORTED -> R.string.source_reported
        VerificationStatus.CONFLICTING -> R.string.source_conflicting
        VerificationStatus.UNKNOWN, null -> R.string.limit_unknown
    },
)

/** States the difference from the limit in words, so colour is never the only signal. */
@Composable
fun SpeedStatusLine(speedKmh: Int?, limit: SpeedLimit?, status: SpeedStatus, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    val difference = if (speedKmh != null && limit != null) speedKmh - limit.kmh else 0
    val text = when {
        speedKmh == null -> stringResource(R.string.status_no_speed)
        status == SpeedStatus.UNKNOWN -> stringResource(R.string.status_follow_signs)
        difference > 0 -> stringResource(R.string.status_over, difference)
        difference == 0 -> stringResource(R.string.status_at)
        else -> stringResource(R.string.status_below, -difference)
    }
    val over = status == SpeedStatus.OVER
    val content = if (over) colors.background else status.color()
    Row(
        modifier
            .background(if (over) status.color() else colors.surfaceHigh, MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (status == SpeedStatus.WITHIN) NavoraIcons.Check else NavoraIcons.Warning,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(24.dp),
        )
        Text(text, style = MaterialTheme.typography.titleMedium, color = if (over) content else colors.text)
    }
}
