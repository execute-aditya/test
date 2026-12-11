package com.waysync.app.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.waysync.app.MainActivity
import com.waysync.app.R
import com.waysync.app.core.network.FcmTokenRequestDto
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.WaySyncApi
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@AndroidEntryPoint
class WaySyncFirebaseMessagingService : FirebaseMessagingService() {

    @Inject lateinit var api: WaySyncApi
    @Inject lateinit var tokenStorage: TokenStorage

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (tokenStorage.accessToken() == null) return
        scope.launch {
            runCatching { api.registerFcmToken(FcmTokenRequestDto(token)) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        ensureChannels()
        val data = message.data
        val type = data["type"].orEmpty()
        val sosEventId = data["sos_event_id"]
        val isSos = type == "sos" || !sosEventId.isNullOrBlank()

        val title = message.notification?.title ?: data["title"] ?: if (isSos) "SOS Alert" else "WaySync Update"
        val body = message.notification?.body ?: data["body"] ?: "Tap to view live trip details"

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sosEventId.isNullOrBlank()) {
                putExtra(EXTRA_SOS_EVENT_ID, sosEventId)
            }
        }
        val pending = PendingIntent.getActivity(
            this,
            (sosEventId ?: type).hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val channelId = if (isSos) CHANNEL_SOS else CHANNEL_TRIP_UPDATES
        val priority = if (isSos) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_waysync)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    private fun ensureChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val sosChannel = NotificationChannel(
            CHANNEL_SOS,
            "SOS emergency alerts",
            NotificationManager.IMPORTANCE_HIGH,
        )
        val tripChannel = NotificationChannel(
            CHANNEL_TRIP_UPDATES,
            "Trip and sync point updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(sosChannel)
        manager.createNotificationChannel(tripChannel)
    }

    companion object {
        const val CHANNEL_SOS = "sos_alerts"
        const val CHANNEL_TRIP_UPDATES = "trip_updates"
        const val EXTRA_SOS_EVENT_ID = "sos_event_id"
    }
}
