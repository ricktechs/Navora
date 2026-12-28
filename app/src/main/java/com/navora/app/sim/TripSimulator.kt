package com.navora.app.sim

import android.util.Log
import com.navora.core.domain.DriveSnapshot
import com.navora.core.domain.GeoPoint
import com.navora.core.domain.Reception
import com.navora.core.domain.RoadSource
import com.navora.core.domain.RouteSource
import com.navora.core.domain.SimulatedTrip
import com.navora.core.domain.TripScore
import com.navora.core.platform.AlertVoice
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Place(val name: String, val latitude: Double, val longitude: Double) {
    companion object {
        fun parse(csv: String) = csv.lines().filter(String::isNotBlank).map { line ->
            line.split(',').let { Place(it[0], it[1].toDouble(), it[2].toDouble()) }
        }
    }
}

data class TripPlan(
    val from: Place,
    val to: Place,
    /** False lets the car choose its speed by the road. */
    val custom: Boolean = false,
    /** Kept while the speed is dynamic, so that switching back does not lose it. */
    val customKmh: Int = 80,
    val reception: Reception = Reception.OPEN,
    /** How many times faster than real time the trip plays. */
    val playback: Int = 1,
) {
    companion object {
        val SPEEDS = 20..160
        val PLAYBACKS = listOf(1, 5, 20)
    }
}

enum class TripProblem { SAME_PLACE, NO_ROUTE, FAILED }

sealed interface TripPhase {
    val plan: TripPlan

    data class Planning(override val plan: TripPlan, val finding: Boolean = false, val problem: TripProblem? = null) : TripPhase

    data class Driving(
        override val plan: TripPlan,
        val snapshot: DriveSnapshot,
        val metres: Double,
        val totalMetres: Double,
        val seconds: Int,
        val score: TripScore,
    ) : TripPhase {
        /** The real time between two positions on the screen. */
        val stepMillis get() = max(1_000 / plan.playback, MIN_STEP_MILLIS)
    }

    data class Finished(
        override val plan: TripPlan,
        val arrived: Boolean,
        val metres: Double,
        val seconds: Int,
        val score: TripScore,
    ) : TripPhase

    companion object {
        /** Five a second is as often as the map needs to move. */
        const val MIN_STEP_MILLIS = 200
    }
}

/** Runs one simulated trip at a time, from choosing the towns to the result. Call it from the main thread. */
class TripSimulator(
    private val scope: CoroutineScope,
    private val roads: RoadSource,
    private val routes: RouteSource,
    private val voice: AlertVoice,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val current = MutableStateFlow<TripPhase?>(null)
    val phase: StateFlow<TripPhase?> = current.asStateFlow()
    private var job: Job? = null
    private var lastPlan: TripPlan? = null

    /** Starts from the last plan, or a trip from Nyeri to Nairobi. */
    fun plan(places: List<Place>) {
        job?.cancel()
        val plan = lastPlan ?: TripPlan(places.first { it.name == "Nyeri" }, places.first { it.name == "Nairobi" })
        current.value = TripPhase.Planning(plan)
    }

    /** Works while planning, and during the trip for the speed and the playback. */
    fun change(change: (TripPlan) -> TripPlan) = current.update {
        when (it) {
            is TripPhase.Planning -> if (it.finding) it else TripPhase.Planning(change(it.plan))
            is TripPhase.Driving -> it.copy(plan = change(it.plan))
            is TripPhase.Finished, null -> it
        }
    }

    fun start() {
        val planning = current.value as? TripPhase.Planning ?: return
        if (planning.finding) return
        val plan = planning.plan
        lastPlan = plan
        if (plan.from == plan.to) {
            current.value = TripPhase.Planning(plan, problem = TripProblem.SAME_PLACE)
            return
        }
        current.value = TripPhase.Planning(plan, finding = true)
        job = scope.launch(worker) {
            try {
                val route = routes.route(plan.from.point, plan.to.point)
                ensureActive()
                if (route == null) {
                    current.value = TripPhase.Planning(plan, problem = TripProblem.NO_ROUTE)
                } else {
                    drive(SimulatedTrip(route, roads, plan.reception), plan)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TripSimulator", "The trip stopped", e)
                current.value = TripPhase.Planning(plan, problem = TripProblem.FAILED)
            }
        }
    }

    private suspend fun drive(trip: SimulatedTrip, plan: TripPlan) {
        var now = plan
        var driving: TripPhase.Driving? = null
        voice.start()
        while (!trip.arrived) {
            val seconds = max(1, now.playback * TripPhase.MIN_STEP_MILLIS / 1_000)
            val begun = System.nanoTime()
            trip.customKmh = now.customKmh.takeIf { now.custom }
            var shown = trip.second()
            repeat(seconds - 1) { if (!trip.arrived) shown = trip.second() }
            val next = TripPhase.Driving(now, shown, trip.metres, trip.totalMetres, trip.seconds, trip.score)
            currentCoroutineContext().ensureActive()
            // The driver may have changed the plan in the meantime, or ended the trip.
            current.update { before ->
                when {
                    driving == null -> if (before is TripPhase.Planning) next else before
                    before is TripPhase.Driving -> next.copy(plan = before.plan)
                    else -> before
                }
            }
            val latest = current.value as? TripPhase.Driving ?: return
            driving = latest
            now = latest.plan
            // Played faster, the car would be past a place before the words were out.
            if (now.playback == 1) voice.onSecond(trip.seconds * 1_000L, trip.motion, trip.road)
            delay(seconds * 1_000L / now.playback - (System.nanoTime() - begun) / 1_000_000)
        }
        finish(arrived = true)
    }

    /** Stops a trip on the way and shows how it went so far. */
    fun end() {
        job?.cancel()
        finish(arrived = false)
    }

    private fun finish(arrived: Boolean) {
        voice.end()
        current.update { if (it is TripPhase.Driving) TripPhase.Finished(it.plan, arrived, it.metres, it.seconds, it.score) else it }
    }

    fun close() {
        job?.cancel()
        if (current.value is TripPhase.Driving) voice.end()
        (current.value as? TripPhase.Finished)?.let { lastPlan = it.plan }
        current.value = null
    }

    private val Place.point get() = GeoPoint(latitude, longitude)
}
