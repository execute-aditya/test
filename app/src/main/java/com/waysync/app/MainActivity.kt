package com.waysync.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.waysync.app.core.designsystem.WaySyncTheme
import com.waysync.app.core.navigation.WaySyncNavHost
import com.waysync.app.core.notifications.WaySyncFirebaseMessagingService
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var deepLinkSosEventId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkSosEventId = intent?.getStringExtra(WaySyncFirebaseMessagingService.EXTRA_SOS_EVENT_ID)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            WaySyncTheme {
                WaySyncNavHost(initialSosEventId = deepLinkSosEventId)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkSosEventId = intent.getStringExtra(WaySyncFirebaseMessagingService.EXTRA_SOS_EVENT_ID)
    }
}
