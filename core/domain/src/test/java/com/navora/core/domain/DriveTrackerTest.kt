package com.navora.core.domain

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveTrackerTest {
    private val tracker = DriveTracker()

    /** A reading [metres] north of the start. */
    private fun fix(
        second: Double,
        metres: Double,
        speed: Float? = 20f,
        accuracy: Float? = 5f,
        speedAccuracy: Float? = 0.5f,
        bearing: Float? = 0f,
    ) = LocationFix((second * 1000).toLong(), -1.27 + metres / 111_320, 36.83, accuracy, speed, speedAccuracy, bearing)

    private fun send(fix: LocationFix): Motion {
        tracker.onFix(fix)
        return tracker.at(fix.elapsedMillis)
    }

    private fun metres(motion: Motion) = (checkNotNull(motion.position).latitude + 1.27) * 111_320

    @Test
    fun `nothing is claimed before the first reading`() {
        assertEquals(Motion.Searching, tracker.at(60_000))
        send(fix(0.0, 0.0, accuracy = 400f))
        assertEquals(Motion.Searching, tracker.at(60_000))
    }

    @Test
    fun `steady wobble is damped`() {
        val shown = (0..20).map { send(fix(it.toDouble(), it * 20.0, speed = if (it % 2 == 0) 20.4f else 19.6f)).speedMps!! }
        val swing = shown.drop(5).zipWithNext { a, b -> abs(a - b) }.max()
        assertTrue("swing $swing", swing < 0.5)
    }

    @Test
    fun `steady acceleration and hard braking are followed within 1 kmh`() {
        var second = 0.0
        var metres = 0.0
        val speeds = List(20) { it * 1.5f } + List(5) { 28.5f - 9f * it }.filter { it >= 0 }
        speeds.forEach { speed ->
            val shown = send(fix(second++, metres, speed)).speedMps!!
            assertEquals(speed.toDouble(), shown, 1 / 3.6)
            metres += speed
        }
    }

    @Test
    fun `a standing car shows zero and keeps its heading`() {
        send(fix(0.0, 0.0, speed = 5f, bearing = 90f))
        val stopped = send(fix(1.0, 2.0, speed = 0.3f, bearing = 271f))
        assertEquals(0.0, stopped.speedMps!!, 0.0)
        assertEquals(90.0, stopped.position!!.bearingDegrees, 0.0)
    }

    @Test
    fun `a single jump is ignored and admitted`() {
        send(fix(0.0, 0.0))
        val jumped = send(fix(1.0, 900.0))
        assertEquals(GpsQuality.REDUCED, jumped.gps)
        assertEquals(0.0, metres(jumped), 1.0)
        val back = send(fix(2.0, 40.0))
        assertEquals(GpsQuality.GOOD, back.gps)
        assertEquals(40.0, metres(back), 1.0)
    }

    @Test
    fun `an impossible speed spike is ignored`() {
        send(fix(0.0, 0.0, speed = 10f))
        assertEquals(10.0, send(fix(1.0, 10.0, speed = 45f)).speedMps!!, 0.01)
    }

    @Test
    fun `a new place is accepted once three readings agree`() {
        send(fix(0.0, 0.0))
        assertEquals(0.0, metres(send(fix(1.0, 900.0))), 1.0)
        assertEquals(0.0, metres(send(fix(2.0, 920.0))), 1.0)
        val moved = send(fix(3.0, 940.0))
        assertEquals(940.0, metres(moved), 1.0)
        assertEquals(GpsQuality.GOOD, moved.gps)
    }

    @Test
    fun `scattered jumps never add up to a new place`() {
        send(fix(0.0, 0.0))
        listOf(900.0, -900.0, 1800.0, -2500.0).forEachIndexed { i, m ->
            assertEquals(0.0, metres(send(fix(i + 1.0, m))), 1.0)
        }
    }

    @Test
    fun `poor accuracy is admitted`() {
        assertEquals(GpsQuality.GOOD, send(fix(0.0, 0.0)).gps)
        assertEquals(GpsQuality.REDUCED, send(fix(1.0, 20.0, accuracy = 40f)).gps)
        assertEquals(GpsQuality.REDUCED, send(fix(2.0, 40.0, speedAccuracy = 4f)).gps)
        assertEquals(GpsQuality.GOOD, send(fix(3.0, 60.0)).gps)
        assertEquals(GpsQuality.REDUCED, send(fix(4.0, 80.0, accuracy = 300f)).gps)
    }

    @Test
    fun `silence weakens, then withdraws the speed but keeps the last place`() {
        send(fix(0.0, 0.0))
        assertEquals(GpsQuality.GOOD, tracker.at(2_000).gps)
        assertEquals(GpsQuality.REDUCED, tracker.at(3_000).gps)
        val lost = tracker.at(5_001)
        assertEquals(GpsQuality.LOST, lost.gps)
        assertNull(lost.speedMps)
        assertNotNull(lost.position)
    }

    @Test
    fun `the far end of a tunnel is accepted at once`() {
        send(fix(0.0, 0.0, speed = 20f))
        val out = send(fix(40.0, 5000.0, speed = 8f))
        assertEquals(GpsQuality.GOOD, out.gps)
        assertEquals(8.0, out.speedMps!!, 0.01)
    }

    @Test
    fun `a missing speed is not guessed`() {
        val motion = send(fix(0.0, 0.0, speed = null))
        assertNull(motion.speedMps)
        assertEquals(GpsQuality.REDUCED, motion.gps)
    }

    @Test
    fun `old and repeated readings are ignored`() {
        send(fix(5.0, 100.0))
        assertEquals(100.0, metres(send(fix(4.0, 80.0))), 1.0)
    }

    @Test
    fun `location switched off is not called a lost signal`() {
        send(fix(0.0, 0.0))
        tracker.onLocationEnabled(false)
        assertEquals(GpsQuality.OFF, tracker.at(0).gps)
        assertNull(tracker.at(0).speedMps)
        tracker.onLocationEnabled(true)
        assertEquals(GpsQuality.GOOD, tracker.at(0).gps)
    }
}
