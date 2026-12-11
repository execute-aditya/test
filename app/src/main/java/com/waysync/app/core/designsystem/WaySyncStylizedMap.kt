package com.waysync.app.core.designsystem

import android.graphics.Color as AndroidColor
import android.location.Location
import android.os.Bundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.RouteOption
import com.waysync.app.core.model.SyncPoint
import com.waysync.app.core.model.TrafficLevel
import com.waysync.app.core.model.TripMember
import com.waysync.app.core.navigation.NavigationMath
import com.waysync.app.R
import kotlin.math.abs
import kotlin.math.roundToInt
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val OPENFREEMAP_LIBERTY_STYLE = "https://tiles.openfreemap.org/styles/liberty"
private const val SRC_ROUTES = "waysync-routes-src"
private const val SRC_TRAFFIC = "waysync-traffic-src"
private const val SRC_MARKERS = "waysync-markers-src"
private const val LYR_ROUTE_CASING = "waysync-route-casing"
private const val LYR_ROUTE_LINE = "waysync-route-line"
private const val LYR_TRAFFIC_LINE = "waysync-traffic-line"
private const val LYR_MARKERS = "waysync-markers-circle"
private const val LYR_MARKER_LABELS = "waysync-markers-label"

private fun GeoPoint.project() = Offset(
    ((19.0 - latitude) * 1000 + 6).toFloat(),
    ((73.5 - longitude) * 1500 - 4).toFloat(),
)

private fun Modifier.at(point: Offset) = layout { measurable, constraints ->
    val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val x = (point.x * constraints.maxWidth / 390 - child.width / 2f).roundToInt()
    val y = (point.y * constraints.maxHeight / 844 - child.height / 2f).roundToInt()
    layout(constraints.maxWidth, constraints.maxHeight) { child.place(x, y) }
}

/**
 * Interactive vector map powered by MapLibre + OpenFreeMap (keyless),
 * with automatic fallback to [StylizedVectorMap] in headless test environments.
 */
@Composable
fun WaySyncStylizedMap(
    routes: List<RouteOption>,
    members: List<TripMember>,
    destination: Place,
    onMemberClick: (TripMember) -> Unit,
    modifier: Modifier = Modifier,
    syncPoint: SyncPoint? = null,
    onSyncPointClick: ((SyncPoint) -> Unit)? = null,
    onDestinationClick: (() -> Unit)? = null,
    isNavigating: Boolean = false,
    userLocation: GeoPoint? = null,
    userBearingDeg: Float = 0f,
    followUser: Boolean = false,
    onUserMapDrag: () -> Unit = {},
    onMapLongClick: ((GeoPoint) -> Unit)? = null,
    showTrafficOverlay: Boolean = true,
    focusPoint: GeoPoint? = null,
) {
    val context = LocalContext.current
    val mapLibreAvailable = remember(context) {
        runCatching { MapLibre.getInstance(context) }.isSuccess
    }

    if (mapLibreAvailable) {
        MapLibreOpenFreeMapSurface(
            routes = routes,
            members = members,
            destination = destination,
            onMemberClick = onMemberClick,
            modifier = modifier,
            syncPoint = syncPoint,
            onSyncPointClick = onSyncPointClick,
            onDestinationClick = onDestinationClick,
            isNavigating = isNavigating,
            userLocation = userLocation,
            userBearingDeg = userBearingDeg,
            followUser = followUser,
            onUserMapDrag = onUserMapDrag,
            onMapLongClick = onMapLongClick,
            showTrafficOverlay = showTrafficOverlay,
            focusPoint = focusPoint,
        )
    } else {
        StylizedVectorMap(
            routes = routes,
            members = members,
            destination = destination,
            onMemberClick = onMemberClick,
            modifier = modifier,
            syncPoint = syncPoint,
            onSyncPointClick = onSyncPointClick,
            onDestinationClick = onDestinationClick,
            isNavigating = isNavigating,
            userLocation = userLocation,
            userBearingDeg = userBearingDeg,
        )
    }
}

@Composable
private fun MapLibreOpenFreeMapSurface(
    routes: List<RouteOption>,
    members: List<TripMember>,
    destination: Place,
    onMemberClick: (TripMember) -> Unit,
    modifier: Modifier = Modifier,
    syncPoint: SyncPoint? = null,
    onSyncPointClick: ((SyncPoint) -> Unit)? = null,
    onDestinationClick: (() -> Unit)? = null,
    isNavigating: Boolean = false,
    userLocation: GeoPoint? = null,
    userBearingDeg: Float = 0f,
    followUser: Boolean = false,
    onUserMapDrag: () -> Unit = {},
    onMapLongClick: ((GeoPoint) -> Unit)? = null,
    showTrafficOverlay: Boolean = true,
    focusPoint: GeoPoint? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember(context) {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(Bundle()) }
    }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleLoaded by remember { mutableStateOf(false) }

    val latestMembers by rememberUpdatedState(members)
    val latestSyncPoint by rememberUpdatedState(syncPoint)
    val latestDestination by rememberUpdatedState(destination)
    val latestOnMemberClick by rememberUpdatedState(onMemberClick)
    val latestOnSyncPointClick by rememberUpdatedState(onSyncPointClick)
    val latestOnDestinationClick by rememberUpdatedState(onDestinationClick)
    val latestOnUserMapDrag by rememberUpdatedState(onUserMapDrag)
    val latestOnMapLongClick by rememberUpdatedState(onMapLongClick)

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            mapRef = map
            map.uiSettings.apply {
                isZoomGesturesEnabled = true
                isScrollGesturesEnabled = true
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isCompassEnabled = false
                isAttributionEnabled = false
                isLogoEnabled = false
            }
            val initial = userLocation ?: members.firstOrNull { it.position != null }?.position ?: destination.location
            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(initial.latitude, initial.longitude))
                .zoom(12.5)
                .build()

            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    latestOnUserMapDrag()
                }
            }
            map.addOnMapLongClickListener { latLng ->
                latestOnMapLongClick?.invoke(GeoPoint(latLng.latitude, latLng.longitude))
                true
            }
            map.addOnMapClickListener { latLng ->
                val screenPt = map.projection.toScreenLocation(latLng)
                val rendered = map.queryRenderedFeatures(screenPt, LYR_MARKERS)
                val hitMemberId = rendered.firstOrNull()?.getStringProperty("member_id")
                if (!hitMemberId.isNullOrBlank()) {
                    val m = latestMembers.firstOrNull { it.user.id == hitMemberId }
                    if (m != null) {
                        latestOnMemberClick(m)
                        return@addOnMapClickListener true
                    }
                }
                val thresholdDeg = 0.004
                val sp = latestSyncPoint
                if (sp != null &&
                    abs(sp.place.location.latitude - latLng.latitude) < thresholdDeg &&
                    abs(sp.place.location.longitude - latLng.longitude) < thresholdDeg
                ) {
                    latestOnSyncPointClick?.invoke(sp)
                    return@addOnMapClickListener true
                }
                val clickedMember = latestMembers.firstOrNull { m ->
                    val pos = m.position ?: return@firstOrNull false
                    abs(pos.latitude - latLng.latitude) < thresholdDeg &&
                        abs(pos.longitude - latLng.longitude) < thresholdDeg
                }
                if (clickedMember != null) {
                    latestOnMemberClick(clickedMember)
                    return@addOnMapClickListener true
                }
                if (abs(latestDestination.location.latitude - latLng.latitude) < thresholdDeg &&
                    abs(latestDestination.location.longitude - latLng.longitude) < thresholdDeg
                ) {
                    latestOnDestinationClick?.invoke()
                    return@addOnMapClickListener true
                }
                false
            }

            map.setStyle(Style.Builder().fromUri(OPENFREEMAP_LIBERTY_STYLE)) { style ->
                ensureOverlayLayers(style)
                runCatching {
                    val lc = map.locationComponent
                    val opts = LocationComponentActivationOptions.builder(context, style)
                        .useDefaultLocationEngine(false)
                        .build()
                    lc.activateLocationComponent(opts)
                    lc.isLocationComponentEnabled = true
                    lc.cameraMode = when {
                        followUser && isNavigating -> CameraMode.TRACKING_COMPASS
                        followUser -> CameraMode.TRACKING
                        else -> CameraMode.NONE
                    }
                    lc.renderMode = RenderMode.COMPASS
                }
                styleLoaded = true
            }
        }
    }

    LaunchedEffect(styleLoaded, routes, members, destination, syncPoint, userLocation, showTrafficOverlay) {
        val map = mapRef ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        if (!styleLoaded) return@LaunchedEffect
        updateOverlaySources(style, routes, members, destination, syncPoint, userLocation, showTrafficOverlay)
    }

    LaunchedEffect(styleLoaded, focusPoint) {
        val map = mapRef ?: return@LaunchedEffect
        if (!styleLoaded || focusPoint == null) return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(focusPoint.latitude, focusPoint.longitude), 15.8),
            500,
        )
    }

    LaunchedEffect(styleLoaded, followUser, isNavigating, userLocation, userBearingDeg) {
        val map = mapRef ?: return@LaunchedEffect
        if (!styleLoaded || userLocation == null) return@LaunchedEffect
        runCatching {
            val lc = map.locationComponent
            if (lc.isLocationComponentActivated) {
                val loc = Location("waysync-gps").apply {
                    latitude = userLocation.latitude
                    longitude = userLocation.longitude
                    bearing = userBearingDeg
                    accuracy = 5f
                    time = System.currentTimeMillis()
                }
                lc.forceLocationUpdate(loc)
                lc.cameraMode = when {
                    followUser && isNavigating -> CameraMode.TRACKING_COMPASS
                    followUser -> CameraMode.TRACKING
                    else -> CameraMode.NONE
                }
            }
        }
        if (!followUser) return@LaunchedEffect
        val cam = if (isNavigating) {
            CameraPosition.Builder()
                .target(LatLng(userLocation.latitude, userLocation.longitude))
                .zoom(16.5)
                .tilt(45.0)
                .bearing(userBearingDeg.toDouble())
                .build()
        } else {
            CameraPosition.Builder()
                .target(LatLng(userLocation.latitude, userLocation.longitude))
                .zoom(15.0)
                .tilt(0.0)
                .bearing(0.0)
                .build()
        }
        map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 500)
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.fillMaxSize(),
    )
}

private fun ensureOverlayLayers(style: Style) {
    if (style.getSource(SRC_ROUTES) == null) {
        style.addSource(GeoJsonSource(SRC_ROUTES))
    }
    if (style.getSource(SRC_TRAFFIC) == null) {
        style.addSource(GeoJsonSource(SRC_TRAFFIC))
    }
    if (style.getSource(SRC_MARKERS) == null) {
        style.addSource(GeoJsonSource(SRC_MARKERS))
    }
    if (style.getLayer(LYR_ROUTE_CASING) == null) {
        style.addLayer(
            LineLayer(LYR_ROUTE_CASING, SRC_ROUTES).withProperties(
                PropertyFactory.lineColor(AndroidColor.WHITE),
                PropertyFactory.lineWidth(9f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }
    if (style.getLayer(LYR_ROUTE_LINE) == null) {
        style.addLayer(
            LineLayer(LYR_ROUTE_LINE, SRC_ROUTES).withProperties(
                PropertyFactory.lineColor(Expression.get("color")),
                PropertyFactory.lineWidth(5.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }
    if (style.getLayer(LYR_TRAFFIC_LINE) == null) {
        style.addLayer(
            LineLayer(LYR_TRAFFIC_LINE, SRC_TRAFFIC).withProperties(
                PropertyFactory.lineColor(Expression.get("color")),
                PropertyFactory.lineWidth(5.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }
    if (style.getLayer(LYR_MARKERS) == null) {
        style.addLayer(
            CircleLayer(LYR_MARKERS, SRC_MARKERS).withProperties(
                PropertyFactory.circleColor(Expression.get("color")),
                PropertyFactory.circleRadius(Expression.get("radius")),
                PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
                PropertyFactory.circleStrokeWidth(2.5f),
            ),
        )
    }
    if (style.getLayer(LYR_MARKER_LABELS) == null) {
        style.addLayer(
            SymbolLayer(LYR_MARKER_LABELS, SRC_MARKERS).withProperties(
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textSize(11f),
                PropertyFactory.textColor(AndroidColor.WHITE),
                PropertyFactory.textAllowOverlap(true),
            ),
        )
    }
}

private fun updateOverlaySources(
    style: Style,
    routes: List<RouteOption>,
    members: List<TripMember>,
    destination: Place,
    syncPoint: SyncPoint?,
    userLocation: GeoPoint?,
    showTrafficOverlay: Boolean,
) {
    val routeFeatures = routes.distinctBy { it.mode to it.polyline }.mapNotNull { route ->
        if (route.polyline.size < 2) return@mapNotNull null
        val pts = route.polyline.map { Point.fromLngLat(it.longitude, it.latitude) }
        Feature.fromGeometry(LineString.fromLngLats(pts)).apply {
            addStringProperty("color", route.mode.color.toHex())
        }
    }
    style.getSourceAs<GeoJsonSource>(SRC_ROUTES)?.setGeoJson(FeatureCollection.fromFeatures(routeFeatures))

    val trafficFeatures = if (showTrafficOverlay) {
        val slowPeers = members.filter { (it.speedKmh ?: 99) < 15 && it.position != null }
        routes.flatMap { route ->
            route.trafficSegments.map { seg ->
                val peerSlowdown = seg.speedKmh > 45f && slowPeers.any { peer ->
                    val pos = peer.position ?: return@any false
                    NavigationMath.distanceToSegmentMeters(pos, seg.start, seg.end) <= 150.0
                }
                val colorHex = when {
                    peerSlowdown || seg.level == TrafficLevel.RED -> "#DC2626"
                    seg.level == TrafficLevel.AMBER -> "#F59E0B"
                    else -> "#16A34A"
                }
                Feature.fromGeometry(
                    LineString.fromLngLats(
                        listOf(
                            Point.fromLngLat(seg.start.longitude, seg.start.latitude),
                            Point.fromLngLat(seg.end.longitude, seg.end.latitude),
                        ),
                    ),
                ).apply {
                    addStringProperty("color", colorHex)
                }
            }
        }
    } else emptyList()
    style.getSourceAs<GeoJsonSource>(SRC_TRAFFIC)?.setGeoJson(FeatureCollection.fromFeatures(trafficFeatures))

    val markerFeatures = mutableListOf<Feature>()
    markerFeatures += Feature.fromGeometry(
        Point.fromLngLat(destination.location.longitude, destination.location.latitude),
    ).apply {
        addStringProperty("color", "#0F172A")
        addNumberProperty("radius", 12)
        addStringProperty("label", "D")
    }

    if (syncPoint != null) {
        markerFeatures += Feature.fromGeometry(
            Point.fromLngLat(syncPoint.place.location.longitude, syncPoint.place.location.latitude),
        ).apply {
            addStringProperty("color", "#F59E0B")
            addNumberProperty("radius", 11)
            addStringProperty("label", "S")
        }
    }

    members.forEach { member ->
        val pos = member.position ?: return@forEach
        markerFeatures += Feature.fromGeometry(Point.fromLngLat(pos.longitude, pos.latitude)).apply {
            addStringProperty("member_id", member.user.id)
            addStringProperty("color", member.user.avatarTone.color.toHex())
            addNumberProperty("radius", 13)
            addStringProperty("label", member.user.initials)
        }
    }

    if (userLocation != null) {
        markerFeatures += Feature.fromGeometry(Point.fromLngLat(userLocation.longitude, userLocation.latitude)).apply {
            addStringProperty("color", "#0E7C86")
            addNumberProperty("radius", 10)
            addStringProperty("label", "")
        }
    }

    style.getSourceAs<GeoJsonSource>(SRC_MARKERS)?.setGeoJson(FeatureCollection.fromFeatures(markerFeatures))
}

private fun Color.toHex(): String {
    val argb = toArgb()
    return String.format("#%06X", 0xFFFFFF and argb)
}

@Composable
private fun StylizedVectorMap(
    routes: List<RouteOption>,
    members: List<TripMember>,
    destination: Place,
    onMemberClick: (TripMember) -> Unit,
    modifier: Modifier = Modifier,
    syncPoint: SyncPoint? = null,
    onSyncPointClick: ((SyncPoint) -> Unit)? = null,
    onDestinationClick: (() -> Unit)? = null,
    isNavigating: Boolean = false,
    userLocation: GeoPoint? = null,
    userBearingDeg: Float = 0f,
) {
    val navTransform = if (isNavigating && userLocation != null) {
        val pt = userLocation.project()
        Modifier.graphicsLayer {
            val dx = (195f - pt.x) * (size.width / 390f)
            val dy = (422f - pt.y) * (size.height / 844f)
            scaleX = 1.35f
            scaleY = 1.35f
            translationX = dx * 0.45f
            translationY = dy * 0.45f
        }
    } else {
        Modifier
    }
    Box(modifier.fillMaxSize().clipToBounds().background(WaySyncColors.Land)) {
        Box(Modifier.fillMaxSize().then(navTransform)) {
            Canvas(Modifier.matchParentSize()) {
                val sx = size.width / 390f
                val sy = size.height / 844f
                scale(sx, sy, pivot = Offset.Zero) { drawCorridor() }
                val casing = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val line = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                routes.distinctBy { it.mode to it.polyline }.forEach { route ->
                    val path = Path()
                    route.polyline.forEachIndexed { index, location ->
                        val point = location.project()
                        if (index == 0) path.moveTo(point.x * sx, point.y * sy)
                        else path.lineTo(point.x * sx, point.y * sy)
                    }
                    drawPath(path, Color.White, style = casing)
                    drawPath(path, route.mode.color, style = line)
                }
            }
            StreetLabel("Panvel", 67f, 572f)
            StreetLabel("NH 48", 140f, 418f)
            StreetLabel("Khopoli", 81f, 303f)
            StreetLabel("Lonavala", 307f, 124f)
            StreetLabel("Old Mumbai–Pune Hwy", 284f, 488f)

            val pin = destination.location.project()
            Box(
                Modifier.at(pin).marker(stringResource(R.string.map_destination, destination.name), onDestinationClick),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(48.dp)) {
                    scale(size.width / 48, size.height / 48, pivot = Offset.Zero) {
                        drawCircle(WaySyncColors.Text.copy(alpha = 0.12f), 18f, Offset(24f, 24f))
                        val path = Path().apply {
                            moveTo(24f, -6f)
                            cubicTo(14f, -6f, 6f, 2f, 6f, 12f)
                            cubicTo(6f, 23f, 24f, 34f, 24f, 34f)
                            cubicTo(24f, 34f, 42f, 23f, 42f, 12f)
                            cubicTo(42f, 2f, 34f, -6f, 24f, -6f)
                            close()
                        }
                        drawPath(path, WaySyncColors.Text)
                        drawPath(path, Color.White, style = Stroke(2f))
                    }
                }
                Icon(Icons.Rounded.Flag, null, Modifier.offset(y = (-12).dp).size(18.dp), tint = Color.White)
            }
            if (syncPoint != null) {
                val point = syncPoint.place.location.project()
                Surface(
                    modifier = Modifier.at(point - Offset(62f, 31f)).clearAndSetSemantics {},
                    shape = CircleShape, color = Color.White, border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Text(syncPoint.place.name, Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                        color = WaySyncColors.Text, style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Box(
                    Modifier.at(point).marker(stringResource(R.string.map_sync, syncPoint.place.name),
                        onSyncPointClick?.let { action -> { action(syncPoint) } })
                        .background(WaySyncColors.Sync.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(32.dp).background(WaySyncColors.Sync, CircleShape)
                        .border(2.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Flag, null, Modifier.size(18.dp), tint = Color.White)
                    }
                }
            }
            members.forEach { member ->
                val position = member.position ?: return@forEach
                key(member.user.id) {
                    val label = stringResource(R.string.map_member, member.user.name, stringResource(member.mode.labelRes))
                    Box(Modifier.at(position.project()).marker(label) { onMemberClick(member) },
                        contentAlignment = Alignment.Center) {
                        InitialsAvatar(
                            initials = member.user.initials,
                            background = member.user.avatarTone.color,
                            mode = member.mode,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
            if (isNavigating && userLocation != null) {
                Box(
                    modifier = Modifier
                        .at(userLocation.project())
                        .size(26.dp)
                        .graphicsLayer { rotationZ = userBearingDeg }
                        .background(WaySyncColors.Primary, CircleShape)
                        .border(3.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .offset(y = (-5).dp)
                            .size(6.dp)
                            .background(Color.White, CircleShape),
                    )
                }
            }
        }
    }
}

private fun Modifier.marker(label: String, onClick: (() -> Unit)?): Modifier {
    val target = size(WaySyncLayout.TouchTarget).semantics { contentDescription = label }
    if (onClick == null) return target
    return target.clickable(
        interactionSource = null,
        indication = ripple(bounded = false, radius = 24.dp),
        role = Role.Button,
        onClick = onClick,
    )
}

@Composable
private fun StreetLabel(text: String, x: Float, y: Float) {
    Text(text, Modifier.at(Offset(x, y)).clearAndSetSemantics {},
        color = WaySyncColors.SecondaryText.copy(alpha = 0.72f),
        style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

private fun DrawScope.drawCorridor() {
    drawPath(Path().apply {
        moveTo(0f, 110f); lineTo(145f, 110f); lineTo(105f, 260f); lineTo(0f, 230f); close()
        moveTo(245f, 320f); lineTo(390f, 320f); lineTo(390f, 500f); lineTo(225f, 460f); close()
    }, WaySyncColors.Park)
    drawPath(Path().apply {
        moveTo(250f, 0f); lineTo(390f, 0f); lineTo(390f, 220f)
        cubicTo(330f, 200f, 295f, 140f, 272f, 75f); close()
        moveTo(0f, 440f); lineTo(95f, 440f)
        cubicTo(80f, 510f, 50f, 560f, 0f, 580f); close()
    }, WaySyncColors.Water)
    val highway = Path().apply {
        moveTo(-20f, 560f)
        cubicTo(80f, 480f, 140f, 390f, 195f, 315f)
        cubicTo(245f, 245f, 280f, 190f, 360f, 145f)
    }
    val crossing = Path().apply {
        moveTo(90f, 0f)
        cubicTo(125f, 140f, 165f, 230f, 215f, 340f)
        cubicTo(260f, 440f, 300f, 520f, 335f, 640f)
    }
    drawPath(highway, WaySyncColors.RoadCasing, style = Stroke(16f, cap = StrokeCap.Round))
    drawPath(crossing, WaySyncColors.RoadCasing, style = Stroke(12f, cap = StrokeCap.Round))
    drawPath(highway, Color.White, style = Stroke(10f, cap = StrokeCap.Round))
    drawPath(crossing, Color.White, style = Stroke(7f, cap = StrokeCap.Round))
}
