package com.navora.core.platform

import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.navora.core.domain.LocationFix
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

internal sealed interface LocationEvent {
    data class Fix(val fix: LocationFix) : LocationEvent
    data class Enabled(val enabled: Boolean) : LocationEvent
}

/**
 * Readings straight from the phone's GPS receiver, about one a second. It needs no Google Play services,
 * and unlike blended network location it reports a speed measured from the satellites.
 */
internal class LocationSource @Inject constructor(@ApplicationContext private val context: Context) {
    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    fun events(): Flow<LocationEvent> = callbackFlow {
        val manager = checkNotNull(context.getSystemService(LocationManager::class.java))
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                trySend(LocationEvent.Fix(location.toFix()))
            }

            override fun onProviderEnabled(provider: String) {
                trySend(LocationEvent.Enabled(true))
            }

            override fun onProviderDisabled(provider: String) {
                trySend(LocationEvent.Enabled(false))
            }
        }
        if (LocationManager.GPS_PROVIDER in manager.allProviders) {
            trySend(LocationEvent.Enabled(manager.isProviderEnabled(LocationManager.GPS_PROVIDER)))
            val request = LocationRequestCompat.Builder(1_000)
                .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
                .setMinUpdateIntervalMillis(500)
                .build()
            LocationManagerCompat.requestLocationUpdates(
                manager, LocationManager.GPS_PROVIDER, request, ContextCompat.getMainExecutor(context), listener,
            )
        }
        awaitClose { LocationManagerCompat.removeUpdates(manager, listener) }
    }.buffer(Channel.UNLIMITED)
}

private fun Location.toFix() = LocationFix(
    elapsedMillis = elapsedRealtimeNanos / 1_000_000,
    latitude = latitude,
    longitude = longitude,
    accuracyMetres = if (hasAccuracy()) accuracy else null,
    speedMps = if (hasSpeed()) speed else null,
    speedAccuracyMps = if (hasSpeedAccuracy()) speedAccuracyMetersPerSecond else null,
    bearingDegrees = if (hasBearing()) bearing else null,
)
