package com.waysync.app.core.data

import android.content.Context
import com.waysync.app.core.network.GroupDto
import com.waysync.app.core.network.RouteOptionDto
import com.waysync.app.core.network.TripDto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

interface WaySyncLocalCache {
    fun loadGroups(): List<GroupDto>
    fun saveGroups(groups: List<GroupDto>)
    fun loadTrips(): List<TripDto>
    fun saveTrips(trips: List<TripDto>)
    fun loadRouteOptions(tripId: String, mode: String): List<RouteOptionDto>
    fun saveRouteOptions(tripId: String, mode: String, routes: List<RouteOptionDto>)
    fun clear()
}

class InMemoryLocalCache : WaySyncLocalCache {
    private var groups: List<GroupDto> = emptyList()
    private var trips: List<TripDto> = emptyList()
    private val routes = mutableMapOf<Pair<String, String>, List<RouteOptionDto>>()

    override fun loadGroups(): List<GroupDto> = groups
    override fun saveGroups(groups: List<GroupDto>) {
        this.groups = groups
    }

    override fun loadTrips(): List<TripDto> = trips
    override fun saveTrips(trips: List<TripDto>) {
        this.trips = trips
    }

    override fun loadRouteOptions(tripId: String, mode: String): List<RouteOptionDto> =
        routes[tripId to mode].orEmpty()

    override fun saveRouteOptions(tripId: String, mode: String, routes: List<RouteOptionDto>) {
        this.routes[tripId to mode] = routes
    }

    override fun clear() {
        groups = emptyList()
        trips = emptyList()
        routes.clear()
    }
}

class SharedPreferencesLocalCache(
    context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
) : WaySyncLocalCache {
    private val prefs = context.getSharedPreferences("waysync_swr_cache", Context.MODE_PRIVATE)

    override fun loadGroups(): List<GroupDto> {
        val raw = prefs.getString(KEY_GROUPS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(GroupDto.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    override fun saveGroups(groups: List<GroupDto>) {
        val raw = json.encodeToString(ListSerializer(GroupDto.serializer()), groups)
        prefs.edit().putString(KEY_GROUPS, raw).apply()
    }

    override fun loadTrips(): List<TripDto> {
        val raw = prefs.getString(KEY_TRIPS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(TripDto.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    override fun saveTrips(trips: List<TripDto>) {
        val raw = json.encodeToString(ListSerializer(TripDto.serializer()), trips)
        prefs.edit().putString(KEY_TRIPS, raw).apply()
    }

    override fun loadRouteOptions(tripId: String, mode: String): List<RouteOptionDto> {
        val raw = prefs.getString("$KEY_ROUTES_PREFIX${tripId}_$mode", null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(RouteOptionDto.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    override fun saveRouteOptions(tripId: String, mode: String, routes: List<RouteOptionDto>) {
        val raw = json.encodeToString(ListSerializer(RouteOptionDto.serializer()), routes)
        prefs.edit().putString("$KEY_ROUTES_PREFIX${tripId}_$mode", raw).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_GROUPS = "cached_groups_v1"
        const val KEY_TRIPS = "cached_trips_v1"
        const val KEY_ROUTES_PREFIX = "cached_routes_v1_"
    }
}
