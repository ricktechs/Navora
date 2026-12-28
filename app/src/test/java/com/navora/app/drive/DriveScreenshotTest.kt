package com.navora.app.drive

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.navora.app.sim.Scenario
import com.navora.app.sim.SimulatedDrive
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.NavoraTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the driving screen without a map engine and compares it with the approved images. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class DriveScreenshotTest(private val case: Case) {
    data class Case(
        val scenario: Scenario,
        val mode: DriveMode,
        val size: String = PHONE,
        val night: Boolean = true,
        val textScale: Float = 1f,
    ) {
        override fun toString() = listOf(
            mode.name, scenario.name, size.substringBefore("-xhdpi"), if (night) "night" else "day", "text$textScale",
        ).joinToString("_").lowercase()
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun matchesApprovedImage() {
        RuntimeEnvironment.setQualifiers(case.size)
        compose.activityRule.scenario.recreate()
        val drive = SimulatedDrive(SimulatedDrive.parseRoute(File("src/main/assets/sim/thika_road_outbound.csv").readText()))
        val snapshot = drive.at(case.scenario.holdAtMetres ?: 0.0)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.textScale)) {
                NavoraTheme(night = case.night) {
                    DriveScreen(
                        DriveUiState(snapshot, DriveOptions(case.mode, case.night, scenario = case.scenario)),
                        onChange = {},
                        onVoice = {},
                        notice = { SimulationStrip(stringResource(case.scenario.label)) {} },
                        map = { modifier ->
                            Box(modifier.background(LocalNavoraColors.current.surfaceHigh), Alignment.Center) { Text("map") }
                        },
                    )
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/$case.png")
    }

    companion object {
        private const val PHONE = "w411dp-h891dp-xhdpi"
        private const val PHONE_WIDE = "w891dp-h411dp-land-xhdpi"
        private const val SMALL = "w320dp-h640dp-xhdpi"
        private const val SMALL_WIDE = "w640dp-h320dp-land-xhdpi"

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Case> = buildList {
            DriveMode.entries.forEach { mode ->
                Scenario.entries.filter { it.holdAtMetres != null }.forEach { add(Case(it, mode)) }
                listOf(PHONE_WIDE, SMALL, SMALL_WIDE).forEach { add(Case(Scenario.CAMERA, mode, it)) }
                listOf(SMALL, SMALL_WIDE).forEach { add(Case(Scenario.CAMERA, mode, it, textScale = 2f)) }
                add(Case(Scenario.OVER, mode, night = false))
                add(Case(Scenario.UNKNOWN, mode, night = false))
            }
        }
    }
}
