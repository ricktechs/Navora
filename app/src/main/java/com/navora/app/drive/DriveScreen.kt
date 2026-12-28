package com.navora.app.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.navora.app.R
import com.navora.core.designsystem.AlertCard
import com.navora.core.designsystem.GpsNotice
import com.navora.core.designsystem.LimitSign
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.SegmentedSwitch
import com.navora.core.designsystem.SpeedGauge
import com.navora.core.designsystem.SpeedReadout
import com.navora.core.designsystem.SpeedStatusLine
import com.navora.core.designsystem.VoiceToggle
import com.navora.core.designsystem.limitSourceText
import com.navora.core.domain.GpsQuality
import com.navora.core.domain.speedStatus

/** Text beyond this scale would push the speed and limit off a small screen. */
private const val MAX_DRIVING_TEXT_SCALE = 1.3f

/**
 * The driving screen. [map] draws the map and [notice] a strip above everything else; both are passed in
 * so the layout can be tested without a map engine.
 */
@Composable
fun DriveScreen(
    state: DriveUiState,
    onChange: ((DriveOptions) -> DriveOptions) -> Unit,
    onVoice: (Boolean) -> Unit,
    notice: @Composable () -> Unit,
    map: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val capped = Density(density.density, density.fontScale.coerceAtMost(MAX_DRIVING_TEXT_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        Column(Modifier.fillMaxSize().background(LocalNavoraColors.current.background)) {
            notice()
            BoxWithConstraints(Modifier.weight(1f)) {
                val wide = maxWidth > maxHeight
                when (state.options.mode) {
                    DriveMode.MAP -> if (wide) MapWide(state, onChange, onVoice, map) else MapTall(state, onChange, onVoice, map)
                    DriveMode.DASHBOARD ->
                        if (wide) DashboardWide(state, onChange, onVoice, map, showMap = maxWidth >= 720.dp)
                        else DashboardTall(state, onChange, onVoice, map, showMap = maxHeight >= 640.dp)
                }
            }
        }
    }
}

@Composable
private fun MapTall(state: DriveUiState, onChange: ((DriveOptions) -> DriveOptions) -> Unit, onVoice: (Boolean) -> Unit, map: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            map(Modifier.fillMaxSize())
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Controls(state, onChange, onVoice)
                Events(state)
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SpeedAndLimit(state, digitHeight = 92.dp, signSize = 96.dp)
            Status(state, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MapWide(state: DriveUiState, onChange: ((DriveOptions) -> DriveOptions) -> Unit, onVoice: (Boolean) -> Unit, map: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(320.dp)
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SpeedAndLimit(state, digitHeight = 84.dp, signSize = 88.dp)
            Status(state, Modifier.fillMaxWidth())
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            map(Modifier.fillMaxSize())
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Controls(state, onChange, onVoice)
                Events(state)
            }
        }
    }
}

@Composable
private fun DashboardTall(
    state: DriveUiState,
    onChange: ((DriveOptions) -> DriveOptions) -> Unit,
    onVoice: (Boolean) -> Unit,
    map: @Composable (Modifier) -> Unit,
    showMap: Boolean,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .then(if (showMap) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Controls(state, onChange, onVoice)
            // Space is always kept for an event, so the gauge does not jump when one appears.
            Box(Modifier.fillMaxWidth().heightIn(min = 72.dp), contentAlignment = Alignment.Center) { EventsOrRoad(state) }
            SpeedGauge(
                state.snapshot.speedKmh,
                state.snapshot.limit,
                state.status(),
                Modifier.weight(1f).fillMaxWidth(),
            )
            LimitAndStatus(state, signSize = 88.dp)
        }
        // On a short screen the gauge needs the room more than the map does.
        if (showMap) {
            map(
                Modifier
                    .fillMaxWidth()
                    .weight(0.28f)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            )
        }
    }
}

@Composable
private fun DashboardWide(
    state: DriveUiState,
    onChange: ((DriveOptions) -> DriveOptions) -> Unit,
    onVoice: (Boolean) -> Unit,
    map: @Composable (Modifier) -> Unit,
    showMap: Boolean,
) {
    Row(Modifier.fillMaxSize()) {
        SpeedGauge(
            state.snapshot.speedKmh,
            state.snapshot.limit,
            state.status(),
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom))
                .padding(12.dp)
                .fillMaxHeight()
                .aspectRatio(1f, matchHeightConstraintsFirst = true),
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Controls(state, onChange, onVoice)
            LimitAndStatus(state, signSize = 80.dp)
            EventsOrRoad(state)
        }
        if (showMap) map(Modifier.width(220.dp).fillMaxHeight())
    }
}

private fun DriveUiState.status() = speedStatus(snapshot.speedKmh, snapshot.limit)

@Composable
private fun Status(state: DriveUiState, modifier: Modifier = Modifier) =
    SpeedStatusLine(state.snapshot.speedKmh, state.snapshot.limit, state.status(), modifier)

@Composable
private fun Controls(state: DriveUiState, onChange: ((DriveOptions) -> DriveOptions) -> Unit, onVoice: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SegmentedSwitch(
            listOf(
                DriveMode.MAP to stringResource(R.string.mode_map),
                DriveMode.DASHBOARD to stringResource(R.string.mode_dashboard),
            ),
            state.options.mode,
            { mode -> onChange { it.copy(mode = mode) } },
            Modifier.weight(1f),
        )
        VoiceToggle(state.voice.on, onVoice)
    }
}

/** A GPS problem replaces the next event: with poor location, an exact distance would mislead. */
@Composable
private fun Events(state: DriveUiState) {
    val alert = state.snapshot.nextAlert
    if (state.gpsDegraded) GpsNotice(state.snapshot.gps) else if (alert != null) AlertCard(alert)
}

private val DriveUiState.gpsDegraded get() = snapshot.gps != GpsQuality.GOOD

@Composable
private fun EventsOrRoad(state: DriveUiState) {
    if (state.gpsDegraded || state.snapshot.nextAlert != null) Events(state) else RoadName(state, Modifier.fillMaxWidth(), TextAlign.Center)
}

@Composable
private fun RoadName(state: DriveUiState, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(
        state.snapshot.roadName ?: stringResource(R.string.road_unknown),
        modifier,
        style = MaterialTheme.typography.titleLarge,
        color = LocalNavoraColors.current.text,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SpeedAndLimit(state: DriveUiState, digitHeight: Dp, signSize: Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                SpeedReadout(state.snapshot.speedKmh, digitHeight)
            }
            LimitSign(state.snapshot.limit, signSize)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoadName(state, Modifier.weight(1f))
            LimitSource(state, Modifier.weight(1f), TextAlign.End)
        }
    }
}

@Composable
private fun LimitSource(state: DriveUiState, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(
        limitSourceText(state.snapshot.limit),
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = LocalNavoraColors.current.textMuted,
        textAlign = align,
    )
}

@Composable
private fun LimitAndStatus(state: DriveUiState, signSize: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        LimitSign(state.snapshot.limit, signSize)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Status(state, Modifier.fillMaxWidth())
            LimitSource(state)
        }
    }
}
