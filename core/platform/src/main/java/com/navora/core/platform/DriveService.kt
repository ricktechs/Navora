package com.navora.core.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.navora.core.domain.DriveTracker
import com.navora.core.domain.LocationFix
import com.navora.core.domain.RoadFollower
import com.navora.core.domain.RoadSource
import com.navora.core.domain.RoadView
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** Keeps GPS running for one drive, with the screen on or off, until the driver ends it. */
@AndroidEntryPoint
class DriveService : Service() {
    @Inject internal lateinit var source: LocationSource
    @Inject lateinit var session: DriveSession
    @Inject lateinit var roads: RoadSource
    @Inject lateinit var alerts: DriveAlerts

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tracking: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    /** Lint cannot see that [canTrack] checks the permission. */
    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START && canTrack(this)) {
            showNotification()
            if (tracking == null) {
                val record = intent.getBooleanExtra(EXTRA_RECORD, false)
                session.start()
                alerts.start()
                // Followed separately, so that loading roads never holds up the speed.
                val fixes = Channel<LocationFix>(Channel.UNLIMITED)
                scope.launch { follow(fixes) }
                tracking = scope.launch { track(record, fixes) }
            }
        } else {
            stopSelf()
        }
        // Android does not let a location service restart itself while the app is closed.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        alerts.end()
        session.end()
        super.onDestroy()
    }

    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    private suspend fun track(record: Boolean, usable: Channel<LocationFix>) {
        val tracker = DriveTracker()
        var recorder = if (record) openRecorder() else null
        val ticks = flow<LocationEvent?> {
            while (true) {
                delay(1_000)
                emit(null)
            }
        }
        try {
            merge(source.events(), ticks).collect { event ->
                when (event) {
                    is LocationEvent.Fix -> {
                        if (tracker.onFix(event.fix)) usable.trySend(event.fix)
                        try {
                            recorder?.add(event.fix)
                        } catch (e: IOException) {
                            // A full disk must not end the drive.
                            Log.w(TAG, "Recording stopped", e)
                            recorder = null
                        }
                    }
                    is LocationEvent.Enabled -> tracker.onLocationEnabled(event.enabled)
                    null -> Unit
                }
                val motion = tracker.at(SystemClock.elapsedRealtime())
                val recording = recorder != null
                session.update { it.copy(motion = motion, recording = recording) }
                if (event == null) alerts.onSecond(SystemClock.elapsedRealtime(), motion, session.drive.value?.road ?: RoadView.Unknown)
            }
        } finally {
            runCatching { recorder?.close() }
        }
    }

    private suspend fun follow(fixes: ReceiveChannel<LocationFix>) {
        val follower = RoadFollower(roads)
        for (fix in fixes) {
            val view = try {
                follower.onFix(fix)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Damaged road data must not end the drive. The road and limit show as unknown.
                Log.w(TAG, "Could not match the road", e)
                RoadView.Unknown
            }
            session.update { it.copy(road = view) }
        }
    }

    private fun openRecorder() = try {
        TripRecorder(this)
    } catch (e: IOException) {
        Log.w(TAG, "Could not record", e)
        null
    }

    private fun showNotification() {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.drive_channel))
                .build(),
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val end = PendingIntent.getService(
            this, 0, Intent(this, DriveService::class.java).setAction(ACTION_END), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_drive_notification)
            .setContentTitle(getString(R.string.drive_notification_title))
            .setContentText(getString(R.string.drive_notification_text))
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.drive_notification_end), end)
            .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    companion object {
        private const val TAG = "DriveService"
        private const val CHANNEL = "drive"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_START = "com.navora.action.START_DRIVE"
        private const val ACTION_END = "com.navora.action.END_DRIVE"
        private const val EXTRA_RECORD = "record"

        /** Approximate location is not enough: it is off by kilometres and has no speed. */
        fun canTrack(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Call only while the app is on screen and [canTrack] is true. */
        fun start(context: Context, record: Boolean) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DriveService::class.java).setAction(ACTION_START).putExtra(EXTRA_RECORD, record),
            )
        }

        fun end(context: Context) {
            context.stopService(Intent(context, DriveService::class.java))
        }
    }
}
