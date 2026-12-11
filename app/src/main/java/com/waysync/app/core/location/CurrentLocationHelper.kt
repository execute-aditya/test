package com.waysync.app.core.location

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.waysync.app.core.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
class CurrentLocationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(context) }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentPoint(): GeoPoint? {
        if (!LocationTrackingService.hasLocationPermission(context)) return null
        val last = withTimeoutOrNull(1_500L) {
            suspendCancellableCoroutine { cont ->
                fusedClient.lastLocation
                    .addOnSuccessListener { loc ->
                        cont.resume(loc?.let { GeoPoint(it.latitude, it.longitude) })
                    }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
        if (last != null) return last
        return withTimeoutOrNull(3_000L) {
            suspendCancellableCoroutine { cont ->
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener { loc ->
                        cont.resume(loc?.let { GeoPoint(it.latitude, it.longitude) })
                    }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
    }
}
