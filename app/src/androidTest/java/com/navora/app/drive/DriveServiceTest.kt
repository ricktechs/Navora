package com.navora.app.drive

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.navora.app.MainActivity
import com.navora.core.domain.GpsQuality
import com.navora.core.platform.DriveService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Feeds the phone's GPS provider with test readings and watches what the real service makes of them. */
@RunWith(AndroidJUnit4::class)
class DriveServiceTest {
    private val activity = ActivityScenarioRule(MainActivity::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"))
        .around(activity)

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager = context.getSystemService(LocationManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private lateinit var viewModel: DriveViewModel
    private var metres = 0.0

    @Before
    @Suppress("DEPRECATION")
    fun replaceGps() {
        shell("appops set ${context.packageName} android:mock_location allow")
        manager.addTestProvider(
            LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true, Criteria.POWER_HIGH, Criteria.ACCURACY_FINE,
        )
        manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        activity.scenario.onActivity { viewModel = ViewModelProvider(it)[DriveViewModel::class.java] }
    }

    @After
    fun restoreGps() {
        shell("input keyevent KEYCODE_WAKEUP")
        DriveService.end(context)
        manager.removeTestProvider(LocationManager.GPS_PROVIDER)
        shell("appops set ${context.packageName} android:mock_location default")
    }

    @Test
    fun speedStaysLiveWithTheScreenOffAndSilenceIsAdmitted() {
        activity.scenario.onActivity { DriveService.start(it, record = false) }
        waitFor { it.drive != null && it.snapshot.gps == GpsQuality.SEARCHING }

        repeat(4) { drive(speed = 10f) }
        waitFor { it.snapshot.speedKmh == 36 && it.snapshot.gps == GpsQuality.GOOD }

        shell("input keyevent KEYCODE_SLEEP")
        SystemClock.sleep(1_000)
        assertFalse("Screen is still on", power.isInteractive)
        repeat(8) { drive(speed = 20f) }
        waitFor { it.snapshot.speedKmh == 72 && it.snapshot.gps == GpsQuality.GOOD }

        waitFor { it.snapshot.gps == GpsQuality.LOST && it.snapshot.speedKmh == null }

        DriveService.end(context)
        waitFor { it.drive == null }
    }

    private fun waitFor(condition: (DriveUiState) -> Boolean) {
        runBlocking { withTimeout(10_000) { viewModel.state.first(condition) } }
    }

    /** One second of driving north. */
    private fun drive(speed: Float) {
        metres += speed
        manager.setTestProviderLocation(
            LocationManager.GPS_PROVIDER,
            Location(LocationManager.GPS_PROVIDER).also {
                it.latitude = -1.27 + metres / 111_320
                it.longitude = 36.835
                it.accuracy = 5f
                it.speed = speed
                it.speedAccuracyMetersPerSecond = 0.4f
                it.bearing = 0f
                it.time = System.currentTimeMillis()
                it.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        SystemClock.sleep(1_000)
    }

    /** Reading to the end waits for the command to finish. */
    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
