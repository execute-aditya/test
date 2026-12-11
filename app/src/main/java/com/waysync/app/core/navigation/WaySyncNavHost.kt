package com.waysync.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.waysync.app.feature.auth.SplashScreen
import kotlinx.serialization.Serializable

@Serializable
private data object Splash

@Composable
fun WaySyncNavHost() {
    NavHost(navController = rememberNavController(), startDestination = Splash) {
        composable<Splash> { SplashScreen() }
    }
}
