package com.waysync.app.core.network

import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class PhotonPlaceSearch @Inject constructor(
    @UnauthenticatedClient private val client: OkHttpClient,
    private val json: Json,
) {
    suspend fun search(query: String, bias: GeoPoint? = null): List<Place> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 3) return@withContext emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val biasQuery = if (bias != null) "&lat=${bias.latitude}&lon=${bias.longitude}" else ""
        val req = Request.Builder()
            .url("https://photon.komoot.io/api/?q=$encoded$biasQuery&limit=5")
            .get()
            .build()
        runCatching {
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
                    val props = obj["properties"]?.jsonObject
                    val name = props?.get("name")?.jsonPrimitive?.content ?: return@mapNotNull null
                    val city = props["city"]?.jsonPrimitive?.content
                        ?: props["state"]?.jsonPrimitive?.content
                    val label = if (!city.isNullOrBlank() && city != name) "$name, $city" else name
                    Place(label, GeoPoint(lat, lng))
                }
            }
        }.getOrDefault(emptyList())
    }
}
