package com.waysync.app.core.designsystem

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import com.waysync.app.BuildConfig
import com.waysync.app.R
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.RouteOption
import com.waysync.app.core.model.SyncPoint
import com.waysync.app.core.model.TripMember
import kotlin.math.roundToInt

// Local schematic projection into the Stitch 390 × 844 corridor, with east towards the top.
// Route vertices, places and member overlays all use the same transform.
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
 * Bounded map surface. Pass trip.selectedRoutes for the live map, or a list of
 * alternatives for route previews. Callers own selection and sheet navigation.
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
) {
    val context = LocalContext.current
    val useGoogleMaps = BuildConfig.MAPS_API_KEY.isNotBlank() &&
        runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)

    if (useGoogleMaps) {
        LiveGoogleMapSurface(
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
private fun LiveGoogleMapSurface(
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
    val initialCenter = userLocation ?: members.firstOrNull { it.position != null }?.position ?: destination.location
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(initialCenter.latitude, initialCenter.longitude), 11f)
    }
    LaunchedEffect(isNavigating, userLocation, userBearingDeg) {
        if (isNavigating && userLocation != null) {
            val cam = CameraPosition.Builder()
                .target(LatLng(userLocation.latitude, userLocation.longitude))
                .zoom(16.2f)
                .tilt(45f)
                .bearing(userBearingDeg)
                .build()
            runCatching { cameraState.animate(CameraUpdateFactory.newCameraPosition(cam), 500) }
        }
    }
    val uiSettings = MapUiSettings(
        zoomControlsEnabled = false,
        myLocationButtonEnabled = false,
        compassEnabled = false,
        mapToolbarEnabled = false,
    )

    GoogleMap(
        modifier = modifier.fillMaxSize(),
        cameraPositionState = cameraState,
        uiSettings = uiSettings,
    ) {
        routes.distinctBy { it.mode to it.polyline }.forEach { route ->
            val pts = route.polyline.map { LatLng(it.latitude, it.longitude) }
            if (pts.size >= 2) {
                Polyline(points = pts, color = Color.White, width = 18f)
                Polyline(points = pts, color = route.mode.color, width = 10f)
            }
        }

        val destLatLng = LatLng(destination.location.latitude, destination.location.longitude)
        MarkerComposable(
            state = rememberMarkerState(key = "dest-${destination.name}", position = destLatLng),
            onClick = {
                onDestinationClick?.invoke()
                true
            },
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(WaySyncColors.Text, CircleShape)
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Flag, contentDescription = destination.name, modifier = Modifier.size(18.dp), tint = Color.White)
            }
        }

        if (syncPoint != null) {
            val syncLatLng = LatLng(syncPoint.place.location.latitude, syncPoint.place.location.longitude)
            MarkerComposable(
                state = rememberMarkerState(key = "sync-${syncPoint.id}", position = syncLatLng),
                onClick = {
                    onSyncPointClick?.invoke(syncPoint)
                    true
                },
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(WaySyncColors.Sync, CircleShape)
                        .border(2.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Flag, contentDescription = syncPoint.place.name, modifier = Modifier.size(18.dp), tint = Color.White)
                }
            }
        }

        members.forEach { member ->
            val pos = member.position ?: return@forEach
            val latLng = LatLng(pos.latitude, pos.longitude)
            MarkerComposable(
                keys = arrayOf<Any>(member.user.id, pos.latitude, pos.longitude, member.mode),
                state = rememberMarkerState(key = "member-${member.user.id}", position = latLng),
                onClick = {
                    onMemberClick(member)
                    true
                },
            ) {
                InitialsAvatar(
                    initials = member.user.initials,
                    background = member.user.avatarTone.color,
                    mode = member.mode,
                )
            }
        }
    }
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
