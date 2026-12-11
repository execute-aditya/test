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
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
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
import com.waysync.app.core.network.TripWebSocketClient
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import javax.inject.Inject

@AndroidEntryPoint
class LocationTrackingService : Service() {

    @Inject lateinit var tripSession: TripSession
    @Inject lateinit var webSocketClient: TripWebSocketClient

    private lateinit var fusedClient: FusedLocationProviderClient
    private var lastSentPoint: GeoPoint? = null
    private var lastSentAtMillis: Long? = null
    private var currentConfig: SamplingConfig = SamplingConfig(4_000L, true)

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val point = GeoPoint(loc.latitude, loc.longitude)
            val nowMillis = System.currentTimeMillis()
            val speedMps = if (loc.hasSpeed()) loc.speed else 0f
            val speedKmh = (speedMps * 3.6f).toInt().coerceAtLeast(0)
            val bearingDeg = if (loc.hasBearing()) loc.bearing else null

            tripSession.updateLocation(point, speedKmh, Instant.ofEpochMilli(nowMillis), bearingDeg)

            if (SamplingPolicy.shouldSend(lastSentPoint, lastSentAtMillis, point, nowMillis)) {
                lastSentPoint = point
                lastSentAtMillis = nowMillis
                webSocketClient.sendLocation(
                    lat = loc.latitude,
                    lng = loc.longitude,
                    accuracy = if (loc.hasAccuracy()) loc.accuracy else null,
                    speed = if (loc.hasSpeed()) loc.speed else null,
                    bearing = if (loc.hasBearing()) loc.bearing else null,
                    ts = Instant.ofEpochMilli(nowMillis).toString(),
                )
            }

            val nextConfig = SamplingPolicy.configFor(
                mode = tripSession.state.value.mode,
                speedMps = speedMps,
                batteryPercent = batteryPercent(),
            )
            if (nextConfig != currentConfig) {
                currentConfig = nextConfig
                requestLocationUpdates(nextConfig)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val tripName = intent?.getStringExtra(EXTRA_TRIP_NAME).orEmpty().ifBlank { "Active trip" }
        try {
            startForegroundCompat(buildNotification(tripName))
        } catch (_: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_STOP) {
            stopTracking()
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

        tripSession.start(tripId, tripName, mode)
        webSocketClient.connect(tripId)

        currentConfig = SamplingPolicy.configFor(mode, speedMps = 5f, batteryPercent = batteryPercent())
        requestLocationUpdates(currentConfig)
        return START_STICKY
    }

    override fun onDestroy() {
        fusedClient.removeLocationUpdates(locationCallback)
        webSocketClient.disconnect()
        tripSession.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopTracking() {
        fusedClient.removeLocationUpdates(locationCallback)
        webSocketClient.disconnect()
        tripSession.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    @SuppressLint("MissingPermission")
    private fun requestLocationUpdates(config: SamplingConfig) {
        val priority = if (config.highAccuracy) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val req = LocationRequest.Builder(priority, config.intervalMillis)
            .setMinUpdateIntervalMillis(config.intervalMillis / 2)
            .build()
        runCatching {
            fusedClient.removeLocationUpdates(locationCallback)
            fusedClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
        }
    }

    private fun batteryPercent(): Int {
        val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return 100
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 } ?: 100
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
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
