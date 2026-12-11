package com.waysync.app.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.waysync.app.MainActivity
import com.waysync.app.R
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.TravelMode
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import javax.inject.Inject

@AndroidEntryPoint
class LocationTrackingService : Service() {

    @Inject lateinit var tripSession: TripSession

    private lateinit var fusedClient: FusedLocationProviderClient
    private var trackingId: String? = null
    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::forward)
        }
    }

    private fun readBatteryTelemetry(): Pair<Int?, Boolean> {
        val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val fallbackPct = if (level >= 0 && scale > 0) (level * 100) / scale else null
        val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
            ?: fallbackPct
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = bm?.isCharging == true ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return cap to charging
    }

    private fun forward(location: Location) {
        if (trackingId == null || tripSession.state.value.activeTripId != trackingId) return
        val (batteryPct, isCharging) = readBatteryTelemetry()
        tripSession.updateLocation(
            point = GeoPoint(location.latitude, location.longitude),
            speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt().coerceAtLeast(0) else 0,
            updatedAt = Instant.ofEpochMilli(location.time),
            bearingDeg = location.bearing.takeIf { location.hasBearing() },
            accuracy = location.accuracy.takeIf { location.hasAccuracy() },
            batteryPercent = batteryPct,
            isCharging = isCharging,
        )
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !hasLocationPermission(this)) {
            tripSession.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        val tripName = intent?.getStringExtra(EXTRA_TRIP_NAME).orEmpty().ifBlank { "Active trip" }
        try {
            startForegroundCompat(buildNotification(tripName))
        } catch (_: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }

        val tripId = intent?.getStringExtra(EXTRA_TRIP_ID).orEmpty()
        val modeName = intent?.getStringExtra(EXTRA_MODE).orEmpty()
        val mode = runCatching { TravelMode.valueOf(modeName) }.getOrDefault(TravelMode.MOTORCYCLE)

        if (tripId.isBlank()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        trackingId = tripId
        tripSession.start(tripId, tripName, mode)
        requestLocationUpdates(tripId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        fusedClient.removeLocationUpdates(locationCallback)
        trackingId = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    private fun requestLocationUpdates(tripId: String) {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000L)
            .setMinUpdateIntervalMillis(1_000L)
            .setWaitForAccurateLocation(false)
            .build()
        try {
            fusedClient.lastLocation.addOnSuccessListener { location ->
                if (location != null && trackingId == tripId && tripSession.state.value.lastPoint == null) {
                    forward(location)
                }
            }
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
                .addOnFailureListener { if (trackingId == tripId) stopSelf() }
        } catch (_: SecurityException) {
            stopSelf()
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live trip location sharing",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(tripName: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LocationTrackingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_waysync)
            .setContentTitle(tripName)
            .setContentText("Sharing live location with your group")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "waysync_live_location"
        private const val NOTIFICATION_ID = 2001
        const val ACTION_STOP = "com.waysync.app.action.STOP_TRACKING"
        const val EXTRA_TRIP_ID = "extra_trip_id"
        const val EXTRA_TRIP_NAME = "extra_trip_name"
        const val EXTRA_MODE = "extra_mode"

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        fun start(context: Context, tripId: String, tripName: String, mode: TravelMode) {
            if (!hasLocationPermission(context)) return
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                putExtra(EXTRA_TRIP_ID, tripId)
                putExtra(EXTRA_TRIP_NAME, tripName)
                putExtra(EXTRA_MODE, mode.name)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationTrackingService::class.java))
        }
    }
}
