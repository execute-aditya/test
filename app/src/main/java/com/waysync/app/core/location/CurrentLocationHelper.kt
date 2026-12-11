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
        val fresh = withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine { cont ->
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener { loc ->
                        val valid = loc?.takeIf { !(it.latitude == 0.0 && it.longitude == 0.0) }
                        if (cont.isActive) cont.resume(valid?.let { GeoPoint(it.latitude, it.longitude) })
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
        if (fresh != null) return fresh

        return withTimeoutOrNull(1_500L) {
            suspendCancellableCoroutine { cont ->
                fusedClient.lastLocation
                    .addOnSuccessListener { loc ->
                        val ageMs = loc?.let { System.currentTimeMillis() - it.time } ?: Long.MAX_VALUE
                        val valid = loc?.takeIf {
                            !(it.latitude == 0.0 && it.longitude == 0.0) && ageMs in 0..60_000L
                        }
                        if (cont.isActive) cont.resume(valid?.let { GeoPoint(it.latitude, it.longitude) })
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
    }
}
