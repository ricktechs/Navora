package com.navora.app.drive

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.navora.core.data.DataPack
import com.navora.core.data.PackFile
import com.navora.core.data.PackManifest
import com.navora.core.data.PackProblem
import com.navora.core.data.PackWork
import com.navora.core.designsystem.LocalNavoraColors
import com.navora.core.designsystem.NavoraTheme
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.GeoPosition
import com.navora.core.domain.GpsQuality
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screens only a real drive shows: starting it, and driving without any limit data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class StartScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun ready() = capture("start_ready") { StartScreen(LocationAccess.GRANTED, {}, {}) }

    @Test
    fun permission() = capture("start_permission") { StartScreen(LocationAccess.NOT_ASKED, {}, {}) }

    @Test
    fun permissionLargeText() = capture("start_permission_small_text2.0", "w320dp-h640dp-xhdpi", textScale = 2f) {
        StartScreen(LocationAccess.NOT_ASKED, {}, {})
    }

    @Test
    fun blockedDay() = capture("start_blocked_day", night = false) { StartScreen(LocationAccess.BLOCKED, {}, {}) }

    @Test
    fun packNone() = capture("pack_none") { Start(null, PackWork.Idle) }

    @Test
    fun packOffer() = capture("pack_offer") { Start(null, PackWork.Offer(manifest)) }

    @Test
    fun packDownloading() = capture("pack_downloading_day", night = false) { Start(null, PackWork.Downloading(61_000_000, 176_000_000)) }

    @Test
    fun packFailed() = capture("pack_failed") { Start(installed, PackWork.Failed(PackProblem.NO_CONNECTION)) }

    @Test
    fun packFailedFromComputer() = capture("pack_failed_from_computer") {
        StartScreen(LocationAccess.GRANTED, {}, {}) {
            PackCard(null, PackWork.Failed(PackProblem.NO_CONNECTION), canDownload = true, {}, {}, {}, fromComputer = true)
        }
    }

    @Test
    fun packInstalled() = capture("pack_installed") { Start(installed, PackWork.UpToDate) }

    private val installed = DataPack("kenya", "2026-12-24.1", 1_798_147_274_000, 0, isMock = false)
    private val manifest = PackManifest(
        "kenya", "2026-12-24.1", 1_798_147_274_000, false,
        PackFile("roads.db.gz", 60_000_000, 112_000_000, ""), PackFile("map.pmtiles", 116_000_000, 116_000_000, ""),
    )

    @Composable
    private fun Start(pack: DataPack?, work: PackWork) =
        StartScreen(LocationAccess.GRANTED, {}, {}) { PackCard(pack, work, canDownload = true, {}, {}, {}) }

    @Test
    fun live() = capture("live_good") { Live(DriveSnapshot(63, null, GpsQuality.GOOD, null, null, GeoPosition(-1.27, 36.8, 0.0))) }

    @Test
    fun searching() = capture("live_searching") { Live(DriveSnapshot(null, null, GpsQuality.SEARCHING, null, null, null)) }

    @Test
    fun locationOff() = capture("live_location_off") { Live(DriveSnapshot(null, null, GpsQuality.OFF, null, null, null)) }

    @Composable
    private fun Live(snapshot: DriveSnapshot) = DriveScreen(
        DriveUiState(snapshot, DriveOptions()),
        onChange = {},
        notice = { LiveStrip(recording = false, onOptions = {}, onEnd = {}) },
        map = { Box(it.background(LocalNavoraColors.current.surfaceHigh)) },
    )

    private fun capture(
        name: String,
        size: String = "w411dp-h891dp-xhdpi",
        night: Boolean = true,
        textScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        RuntimeEnvironment.setQualifiers(size)
        compose.activityRule.scenario.recreate()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textScale)) {
                NavoraTheme(night, content)
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }
}
