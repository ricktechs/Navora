package com.navora.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.navora.core.domain.AlertKind
import com.navora.core.domain.GpsQuality
import com.navora.core.domain.SpeedLimit
import com.navora.core.domain.UpcomingAlert
import com.navora.core.domain.VerificationStatus
import com.navora.core.domain.roundForDisplay

/** Smallest touch target in driving mode, above Android's usual 48 dp. */
private val DrivingTarget = 56.dp

@Composable
private fun distanceText(metres: Int): String {
    val rounded = roundForDisplay(metres)
    return if (rounded >= 1000) {
        stringResource(R.string.distance_km, String.format(LocalConfiguration.current.locales[0], "%.1f", rounded / 1000f))
    } else {
        stringResource(R.string.distance_m, rounded)
    }
}

/** The single next event. Unconfirmed ones are worded and coloured differently. */
@Composable
fun AlertCard(alert: UpcomingAlert, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    val title = stringResource(
        when (alert.kind) {
            AlertKind.FIXED_CAMERA -> if (alert.confirmed) R.string.alert_camera else R.string.alert_camera_reported
            AlertKind.LIMIT_CHANGE -> R.string.alert_limit_change
            AlertKind.SCHOOL_ZONE -> R.string.alert_school
        },
    )
    val limit = alert.limitKmh
    val detail = when {
        !alert.confirmed -> stringResource(R.string.alert_unconfirmed)
        limit != null -> stringResource(R.string.alert_limit, limit)
        else -> stringResource(R.string.alert_limit_unknown)
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.surface, MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (alert.kind == AlertKind.LIMIT_CHANGE && limit != null) {
            LimitSign(SpeedLimit(limit, VerificationStatus.SIGNAGE_VERIFIED.takeIf { alert.confirmed } ?: VerificationStatus.COMMUNITY_REPORTED), 44.dp)
        } else {
            Icon(
                if (alert.kind == AlertKind.SCHOOL_ZONE) NavoraIcons.School else NavoraIcons.Camera,
                contentDescription = null,
                tint = if (alert.confirmed) colors.accent else colors.unknown,
                modifier = Modifier.size(36.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
        }
        Text(distanceText(alert.distanceMetres), style = MaterialTheme.typography.headlineSmall, color = colors.text)
    }
}

/** Shown only when location is degraded. */
@Composable
fun GpsNotice(gps: GpsQuality, modifier: Modifier = Modifier) {
    if (gps == GpsQuality.GOOD) return
    val colors = LocalNavoraColors.current
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.surface, MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NavoraIcons.Warning, contentDescription = null, tint = colors.near, modifier = Modifier.size(24.dp))
        Text(
            stringResource(
                when (gps) {
                    GpsQuality.LOST -> R.string.gps_lost
                    GpsQuality.SEARCHING -> R.string.gps_searching
                    GpsQuality.OFF -> R.string.gps_off
                    GpsQuality.GOOD, GpsQuality.REDUCED -> R.string.gps_reduced
                },
            ),
            style = MaterialTheme.typography.titleSmall,
            color = colors.text,
        )
    }
}

@Composable
fun <T> SegmentedSwitch(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    Row(
        modifier
            .background(colors.surface, MaterialTheme.shapes.medium)
            .height(IntrinsicSize.Min)
            .selectableGroup(),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = DrivingTarget)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(active, role = Role.RadioButton) { onSelect(value) }
                    .background(if (active) colors.accent else colors.surface)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.onAccent else colors.text,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun VoiceToggle(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalNavoraColors.current
    Box(
        modifier
            .size(DrivingTarget)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surface)
            .toggleable(on, role = Role.Switch, onValueChange = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (on) NavoraIcons.VoiceOn else NavoraIcons.VoiceOff,
            contentDescription = stringResource(R.string.voice_alerts),
            tint = if (on) colors.text else colors.unknown,
            modifier = Modifier.size(28.dp),
        )
    }
}
