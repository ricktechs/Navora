package com.navora.app.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.navora.app.R
import com.navora.app.sim.Place
import com.navora.app.sim.TripPhase
import com.navora.app.sim.TripPlan
import com.navora.app.sim.TripProblem
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.SegmentedSwitch
import com.navora.core.domain.Reception
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/** Chooses the towns, the car's speed and the made-up GPS for a simulated trip. */
@Composable
fun TripSetupScreen(
    phase: TripPhase.Planning,
    places: List<Place>,
    hasRoads: Boolean,
    onChange: ((TripPlan) -> TripPlan) -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalNavoraColors.current
    val plan = phase.plan
    /** True while choosing the start, false the end. */
    var choosingFrom by rememberSaveable { mutableStateOf<Boolean?>(null) }

    TripPage(stringResource(R.string.trip_title)) {
        Text(stringResource(R.string.trip_explanation), style = MaterialTheme.typography.bodyLarge, color = colors.textMuted)
        PlaceRow(stringResource(R.string.trip_from), plan.from.name) { choosingFrom = true }
        PlaceRow(stringResource(R.string.trip_to), plan.to.name) { choosingFrom = false }
        TextButton({ onChange { it.copy(from = it.to, to = it.from) } }, Modifier.heightIn(min = 48.dp).align(Alignment.End)) {
            Text(stringResource(R.string.trip_swap), style = MaterialTheme.typography.labelLarge)
        }
        SpeedChoice(plan, onChange)
        Heading(stringResource(R.string.trip_gps))
        SegmentedSwitch(
            listOf(
                Reception.OPEN to stringResource(R.string.trip_gps_open),
                Reception.CITY to stringResource(R.string.trip_gps_city),
                Reception.POOR to stringResource(R.string.trip_gps_poor),
            ),
            plan.reception,
            { reception -> onChange { it.copy(reception = reception) } },
            Modifier.fillMaxWidth(),
        )
        PlaybackChoice(plan, onChange)
        val problem = when {
            !hasRoads -> R.string.trip_no_roads
            phase.problem == TripProblem.SAME_PLACE -> R.string.trip_same_place
            phase.problem == TripProblem.NO_ROUTE -> R.string.trip_no_route
            phase.problem == TripProblem.FAILED -> R.string.trip_failed
            else -> null
        }
        if (problem != null) Text(stringResource(problem), style = MaterialTheme.typography.bodyLarge, color = colors.near)
        Button(
            onStart,
            Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 64.dp),
            enabled = hasRoads && !phase.finding,
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(
                stringResource(if (phase.finding) R.string.trip_finding else R.string.trip_start),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        TextButton(onClose, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.trip_back), style = MaterialTheme.typography.titleMedium)
        }
    }

    choosingFrom?.let { from ->
        PlaceSheet(
            stringResource(if (from) R.string.trip_from else R.string.trip_to), places,
            onChoose = { place ->
                onChange { if (from) it.copy(from = place) else it.copy(to = place) }
                choosingFrom = null
            },
            onClose = { choosingFrom = null },
        )
    }
}

/** What the app showed on a simulated trip, next to what was true. */
@Composable
fun TripResultScreen(result: TripPhase.Finished, onAgain: () -> Unit, onClose: () -> Unit) {
    val colors = LocalNavoraColors.current
    val score = result.score
    TripPage(
        if (result.arrived) stringResource(R.string.trip_arrived, result.plan.to.name) else stringResource(R.string.trip_ended),
    ) {
        Text(
            stringResource(R.string.trip_driven, kilometres(result.metres), duration(result.seconds)),
            style = MaterialTheme.typography.titleLarge,
            color = colors.text,
        )
        ScoreCard(stringResource(R.string.trip_result_name), score.nameRight, score.named, score.nameWrong, score.moving)
        ScoreCard(stringResource(R.string.trip_result_limit), score.limitRight, score.limited, score.limitWrong, score.moving)
        Text(
            stringResource(R.string.trip_result_limited, percent(score.limited, score.moving)) + " " +
                stringResource(R.string.trip_result_about),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted,
        )
        Button(onAgain, Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 64.dp), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.trip_again), style = MaterialTheme.typography.titleLarge)
        }
        TextButton(onClose, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.trip_done), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Always visible during a simulated trip, so it can never pass for a real drive. */
@Composable
fun TripStrip(trip: TripPhase.Driving, onClick: () -> Unit) {
    val colors = LocalNavoraColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceHigh).statusBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(
                R.string.trip_strip, trip.plan.from.name, trip.plan.to.name, kilometres(trip.metres), kilometres(trip.totalMetres),
            ),
            Modifier.weight(1f).padding(start = 20.dp, top = 8.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelMedium,
            color = colors.near,
        )
        TextButton(onClick, Modifier.heightIn(min = 56.dp).padding(horizontal = 8.dp), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.trip_change_speed), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Changes the car's speed and the playback while the trip goes on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripSheet(
    trip: TripPhase.Driving,
    options: DriveOptions,
    onOptions: ((DriveOptions) -> DriveOptions) -> Unit,
    onChange: ((TripPlan) -> TripPlan) -> Unit,
    onVoice: () -> Unit,
    onEnd: () -> Unit,
    onClose: () -> Unit,
) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SpeedChoice(trip.plan, onChange)
        PlaybackChoice(trip.plan, onChange)
        SegmentedSwitch(
            listOf(true to stringResource(R.string.night), false to stringResource(R.string.day)),
            options.night,
            { night -> onOptions { it.copy(night = night) } },
            Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        TextButton(onVoice, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleMedium)
        }
        TextButton(
            {
                onClose()
                onEnd()
            },
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.trip_end), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun SpeedChoice(plan: TripPlan, onChange: ((TripPlan) -> TripPlan) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val label = stringResource(R.string.trip_speed)
    val kmh = stringResource(R.string.trip_kmh, plan.customKmh)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Heading(label)
        if (plan.custom) Text(kmh, style = MaterialTheme.typography.titleLarge, color = LocalNavoraColors.current.text)
    }
    SegmentedSwitch(
        listOf(false to stringResource(R.string.trip_speed_dynamic), true to stringResource(R.string.trip_speed_custom)),
        plan.custom,
        { custom -> onChange { it.copy(custom = custom) } },
        Modifier.fillMaxWidth(),
    )
    if (plan.custom) {
        val range = TripPlan.SPEEDS
        Slider(
            plan.customKmh.toFloat(),
            { value -> onChange { it.copy(customKmh = (value / SPEED_STEP).roundToInt() * SPEED_STEP) } },
            Modifier.semantics {
                contentDescription = label
                stateDescription = kmh
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / SPEED_STEP - 1,
        )
    }
    Text(
        stringResource(if (plan.custom) R.string.trip_speed_custom_about else R.string.trip_speed_dynamic_about),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalNavoraColors.current.textMuted,
    )
}

@Composable
private fun PlaybackChoice(plan: TripPlan, onChange: ((TripPlan) -> TripPlan) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Heading(stringResource(R.string.trip_playback))
    SegmentedSwitch(
        TripPlan.PLAYBACKS.map { it to stringResource(R.string.trip_times, it) },
        plan.playback,
        { playback -> onChange { it.copy(playback = playback) } },
        Modifier.fillMaxWidth(),
    )
    Text(
        stringResource(R.string.trip_playback_about),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalNavoraColors.current.textMuted,
    )
}

@Composable
private fun TripPage(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalNavoraColors.current
    Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = colors.text)
            content()
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = LocalNavoraColors.current.text)

@Composable
private fun PlaceRow(label: String, name: String, onClick: () -> Unit) {
    val colors = LocalNavoraColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surface, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.widthIn(min = 48.dp), style = MaterialTheme.typography.bodyLarge, color = colors.textMuted)
        Text(name, style = MaterialTheme.typography.titleLarge, color = colors.text)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceSheet(title: String, places: List<Place>, onChoose: (Place) -> Unit, onClose: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    val found = remember(search, places) { places.filter { search.plain() in it.name.plain() }.sortedBy { !it.name.plain().startsWith(search.plain()) } }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                search, { search = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.trip_search)) },
                singleLine = true,
            )
            if (found.isEmpty()) Text(stringResource(R.string.trip_no_town), style = MaterialTheme.typography.bodyLarge)
            LazyColumn {
                items(found, key = { it.name }) { place ->
                    Box(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(place) }.heightIn(min = 52.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(place.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** [right] is out of the time the road had one, and [wrong] out of all the time, as one can be shown where there is none. */
@Composable
private fun ScoreCard(title: String, right: Int, whole: Int, wrong: Int, moving: Int) {
    val colors = LocalNavoraColors.current
    Column(
        Modifier.fillMaxWidth().background(colors.surface, MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
        if (whole == 0) {
            Text(stringResource(R.string.trip_result_none), style = MaterialTheme.typography.bodyLarge, color = colors.textMuted)
        } else {
            Text(stringResource(R.string.trip_result_right, percent(right, whole)), style = MaterialTheme.typography.bodyLarge, color = colors.text)
        }
        Text(stringResource(R.string.trip_result_wrong, percent(wrong, moving)), style = MaterialTheme.typography.bodyLarge, color = colors.text)
    }
}

private const val SPEED_STEP = 5

/** Without accents or capitals, so that Kiganjo finds Kĩganjo. */
private fun String.plain() = Normalizer.normalize(trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)

private fun kilometres(metres: Double) = "%.0f".format(metres / 1000)

/** Never rounds a few wrong seconds down to none, or up to all being right. */
internal fun percent(part: Int, whole: Int): String {
    val share = if (whole == 0) 0.0 else 100.0 * part / whole
    return when {
        part > 0 && share < 0.1 -> "under 0.1%"
        part < whole && share > 99.9 -> "over 99.9%"
        else -> "%.1f%%".format(share)
    }
}

@Composable
private fun duration(seconds: Int): String {
    val minutes = seconds / 60
    return if (minutes < 60) stringResource(R.string.trip_minutes, minutes) else stringResource(R.string.trip_hours, minutes / 60, minutes % 60)
}
