package com.navora.app.drive

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.navora.app.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses no Compose test rule: its controlled clock changes frame timing and hides the fault tested here. */
@RunWith(AndroidJUnit4::class)
class ModeSwitchTest {
    @get:Rule
    val activity = ActivityScenarioRule(MainActivity::class.java)

    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

    /** The live map moves into a box of another size and must fill it, not leave part of it black. */
    @Test
    fun mapFillsTheScreenAfterReturningFromTheDashboard() {
        SystemClock.sleep(2_000)
        click("Try a simulated drive")
        SystemClock.sleep(4_000)
        assertTrue("Map is black at launch", middleOfScreenIsDrawn())
        repeat(2) {
            click("Dashboard")
            SystemClock.sleep(2_000)
            click("Map")
            SystemClock.sleep(2_500)
            assertTrue("Map is black after switch ${it + 1}", middleOfScreenIsDrawn())
        }
    }

    private fun click(label: String) {
        val node = checkNotNull(automation.rootInActiveWindow?.find(label)) { "No $label on screen" }
        val bounds = Rect().also(node::getBoundsInScreen)
        automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").close()
    }

    private fun AccessibilityNodeInfo.find(label: String): AccessibilityNodeInfo? =
        if (text?.toString() == label) this
        else (0 until childCount).firstNotNullOfOrNull { getChild(it)?.find(label) }

    /** The map has its own drawing surface, so only a picture of the real screen shows what is visible. */
    private fun middleOfScreenIsDrawn(): Boolean {
        val screen = automation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        // Undrawn areas can come back transparent, so compare colour and ignore opacity.
        return (1..19).all { screen.getPixel(screen.width * it / 20, screen.height * 6 / 10) and 0xFFFFFF != 0 }
    }
}
