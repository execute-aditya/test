package com.waysync.app.core.network

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class PhotonPlaceSearch @Inject constructor(
    @ApplicationContext private val context: Context,
    @UnauthenticatedClient private val client: OkHttpClient,
    private val json: Json,
) {
    suspend fun search(query: String, bias: GeoPoint? = null): List<Place> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 3) return@withContext emptyList()

        val combined = mutableListOf<Place>()
        combined += queryPhoton(trimmed, bias)

        if (combined.size < 2) {
            combined += queryAndroidGeocoder(trimmed)
        }
        if (combined.isEmpty()) {
            combined += queryNominatim(trimmed)
        }

        combined.distinctBy { it.name.lowercase(Locale.US) }.take(6)
    }

    private fun queryPhoton(query: String, bias: GeoPoint?): List<Place> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val biasQuery = if (bias != null) "&lat=${bias.latitude}&lon=${bias.longitude}" else ""
        val req = Request.Builder()
            .url("https://photon.komoot.io/api/?q=$encoded$biasQuery&limit=6")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string() ?: return@use emptyList()
                val root = json.parseToJsonElement(body).jsonObject
                val features = root["features"]?.jsonArray ?: return@use emptyList()
                features.mapNotNull { el ->
                    val obj = el.jsonObject
                    val coords = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return@mapNotNull null
                    val lng = coords.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                    val lat = coords.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                    val props = obj["properties"]?.jsonObject ?: return@mapNotNull null
                    val parts = listOfNotNull(
                        props["name"]?.jsonPrimitive?.content,
                        props["street"]?.jsonPrimitive?.content,
                        props["city"]?.jsonPrimitive?.content ?: props["district"]?.jsonPrimitive?.content,
                        props["state"]?.jsonPrimitive?.content,
                    ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
                    if (parts.isEmpty()) return@mapNotNull null
                    Place(parts.joinToString(", "), GeoPoint(lat, lng))
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun queryAndroidGeocoder(query: String): List<Place> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context, Locale.getDefault())
        val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(4_000L) {
                suspendCancellableCoroutine { cont ->
                    runCatching {
                        geocoder.getFromLocationName(query, 5) { list ->
                            if (cont.isActive) cont.resume(list)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                }
            }.orEmpty()
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(query, 5).orEmpty()
            }.getOrDefault(emptyList())
        }
        return addresses.mapNotNull { addr ->
            val parts = listOfNotNull(
                addr.featureName,
                addr.thoroughfare,
                addr.locality ?: addr.subAdminArea,
                addr.adminArea,
            ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val label = parts.ifEmpty { listOfNotNull(addr.getAddressLine(0)) }.joinToString(", ")
            if (label.isBlank()) null else Place(label, GeoPoint(addr.latitude, addr.longitude))
        }
    }

    private fun queryNominatim(query: String): List<Place> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&addressdetails=1&limit=5")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string() ?: return@use emptyList()
                val arr = json.parseToJsonElement(body).jsonArray
                arr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val lat = obj["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
                    val lng = obj["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
                    val display = obj["display_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val shortLabel = display.split(",").take(3).joinToString(",") { it.trim() }.trim()
                    Place(shortLabel.ifBlank { display }, GeoPoint(lat, lng))
                }
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val USER_AGENT = "WaySync-Android/1.0"
    }
}
