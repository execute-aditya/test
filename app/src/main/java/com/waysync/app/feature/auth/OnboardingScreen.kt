package com.waysync.app.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.TravelMode
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val titleRes: Int,
    val bodyRes: Int,
)

private val pages = listOf(
    OnboardingPage(R.string.intro_map, R.string.intro_map_body),
    OnboardingPage(R.string.intro_routes, R.string.intro_routes_body),
    OnboardingPage(R.string.intro_sync, R.string.intro_sync_body),
)

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = WaySyncLayout.PageMargin),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                TextButton(
                    onClick = onFinish,
                    modifier = Modifier.heightIn(min = WaySyncLayout.TouchTarget),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = stringResource(R.string.skip),
                        style = MaterialTheme.typography.labelLarge,
                        color = WaySyncColors.Primary,
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { pageIndex ->
                val page = pages[pageIndex]
                Column(
                    modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        when (pageIndex) {
                            0 -> OnboardingMapConvergenceGraphic()
                            1 -> OnboardingModeRoutesGraphic()
                            else -> OnboardingSyncSafetyGraphic()
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(page.titleRes),
                            style = MaterialTheme.typography.headlineSmall,
                            color = WaySyncColors.Text,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(page.bodyRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = WaySyncColors.SecondaryText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(pages.size) { idx ->
                        val active = idx == pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(if (active) WaySyncColors.Primary else WaySyncColors.Border),
                        )
                    }
                }

                val isLast = pagerState.currentPage == pages.lastIndex
                WaySyncPrimaryButton(
                    text = stringResource(if (isLast) R.string.get_started else R.string.next),
                    onClick = {
                        if (isLast) onFinish()
                        else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    },
                )
            }
        }
    }
}

@Composable
private fun OnboardingMapConvergenceGraphic() {
    BoxWithConstraints(Modifier.fillMaxSize().background(WaySyncColors.Land)) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 350f
            val sy = size.height / 396f
            scale(sx, sy, pivot = Offset.Zero) {
                drawBaseLandscape(
                    park1 = Path().apply { moveTo(0f, 0f); lineTo(145f, 0f); lineTo(118f, 96f); lineTo(0f, 80f); close() },
                    park2 = Path().apply { moveTo(235f, 285f); lineTo(350f, 285f); lineTo(350f, 396f); lineTo(205f, 396f); close() },
                    water = Path().apply {
                        moveTo(250f, 0f); lineTo(350f, 0f); lineTo(350f, 168f)
                        cubicTo(312f, 152f, 288f, 118f, 272f, 78f); close()
                    },
                )
                val road1 = Path().apply { moveTo(-12f, 140f); cubicTo(85f, 130f, 140f, 165f, 195f, 190f); cubicTo(255f, 218f, 305f, 210f, 362f, 195f) }
                val road2 = Path().apply { moveTo(168f, -10f); cubicTo(162f, 85f, 180f, 140f, 175f, 210f); cubicTo(170f, 280f, 155f, 340f, 162f, 406f) }
                drawRoad(road1, 14f, 9f)
                drawRoad(road2, 14f, 9f)

                val dash = Stroke(3f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
                drawPath(Path().apply { moveTo(72f, 88f); quadraticTo(125f, 132f, 175f, 188f) }, TravelMode.MOTORCYCLE.color, style = dash)
                drawPath(Path().apply { moveTo(278f, 104f); quadraticTo(232f, 148f, 175f, 188f) }, TravelMode.CAR.color, style = dash)
                drawPath(Path().apply { moveTo(76f, 298f); quadraticTo(128f, 242f, 175f, 188f) }, TravelMode.BICYCLE.color, style = dash)
                drawPath(Path().apply { moveTo(272f, 308f); quadraticTo(226f, 248f, 175f, 188f) }, TravelMode.WALKING.color, style = dash)
            }
        }
        DestinationPin(Modifier.align(Alignment.Center))
        GraphicAvatar("AD", AvatarTone.TEAL.color, TravelMode.MOTORCYCLE.color, Modifier.align(Alignment.TopStart).offset(x = maxWidth * 0.14f, y = maxHeight * 0.16f))
        GraphicAvatar("SN", AvatarTone.NAVY.color, TravelMode.CAR.color, Modifier.align(Alignment.TopEnd).offset(x = -maxWidth * 0.14f, y = maxHeight * 0.20f))
        GraphicAvatar("RN", AvatarTone.SLATE.color, TravelMode.BICYCLE.color, Modifier.align(Alignment.BottomStart).offset(x = maxWidth * 0.15f, y = -maxHeight * 0.19f))
        GraphicAvatar("PR", AvatarTone.TEAL.color, TravelMode.WALKING.color, Modifier.align(Alignment.BottomEnd).offset(x = -maxWidth * 0.16f, y = -maxHeight * 0.16f))
    }
}

@Composable
private fun OnboardingModeRoutesGraphic() {
    BoxWithConstraints(Modifier.fillMaxSize().background(WaySyncColors.Land)) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 350f
            val sy = size.height / 396f
            scale(sx, sy, pivot = Offset.Zero) {
                drawBaseLandscape(
                    park1 = Path().apply { moveTo(0f, 245f); lineTo(115f, 245f); lineTo(95f, 396f); lineTo(0f, 396f); close() },
                    park2 = Path().apply { moveTo(210f, 0f); lineTo(350f, 0f); lineTo(350f, 98f); lineTo(242f, 75f); close() },
                    water = Path().apply {
                        moveTo(0f, 0f); lineTo(125f, 0f)
                        cubicTo(110f, 55f, 82f, 95f, 45f, 120f); lineTo(0f, 135f); close()
                    },
                )
                drawRoad(Path().apply { moveTo(-10f, 185f); lineTo(360f, 185f) }, 14f, 9f)
                drawRoad(Path().apply { moveTo(175f, -10f); lineTo(175f, 406f) }, 14f, 9f)

                val routes = listOf(
                    TravelMode.MOTORCYCLE to Path().apply { moveTo(48f, 334f); cubicTo(65f, 250f, 115f, 215f, 175f, 185f); cubicTo(220f, 162f, 248f, 135f, 268f, 102f) },
                    TravelMode.CAR to Path().apply { moveTo(298f, 330f); cubicTo(295f, 255f, 280f, 212f, 275f, 162f); cubicTo(272f, 132f, 270f, 118f, 268f, 102f) },
                    TravelMode.BICYCLE to Path().apply { moveTo(52f, 204f); cubicTo(112f, 198f, 148f, 158f, 188f, 132f); cubicTo(222f, 110f, 245f, 106f, 268f, 102f) },
                    TravelMode.WALKING to Path().apply { moveTo(168f, 340f); cubicTo(172f, 280f, 182f, 225f, 212f, 175f); cubicTo(235f, 138f, 252f, 118f, 268f, 102f) },
                )
                val casing = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val line = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                routes.forEach { (mode, path) ->
                    drawPath(path, Color.White, style = casing)
                    drawPath(path, mode.color, style = line)
                }
                val starts = listOf(
                    TravelMode.MOTORCYCLE to Offset(48f, 334f),
                    TravelMode.CAR to Offset(298f, 330f),
                    TravelMode.BICYCLE to Offset(52f, 204f),
                    TravelMode.WALKING to Offset(168f, 340f),
                )
                starts.forEach { (mode, pt) ->
                    drawCircle(Color.White, 12f, pt)
                    drawCircle(mode.color, 9f, pt)
                }
            }
        }
        DestinationPin(Modifier.align(Alignment.TopEnd).offset(x = -maxWidth * 0.16f, y = maxHeight * 0.18f))
    }
}

@Composable
private fun OnboardingSyncSafetyGraphic() {
    BoxWithConstraints(Modifier.fillMaxSize().background(WaySyncColors.Land)) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 350f
            val sy = size.height / 396f
            scale(sx, sy, pivot = Offset.Zero) {
                drawBaseLandscape(
                    park1 = Path().apply { moveTo(0f, 0f); lineTo(120f, 0f); lineTo(95f, 110f); lineTo(0f, 95f); close() },
                    park2 = Path(),
                    water = Path().apply {
                        moveTo(235f, 260f); lineTo(350f, 260f); lineTo(350f, 396f); lineTo(195f, 396f)
                        cubicTo(205f, 330f, 220f, 295f, 235f, 260f); close()
                    },
                )
                drawRoad(Path().apply { moveTo(-12f, 310f); cubicTo(80f, 265f, 135f, 225f, 180f, 185f); cubicTo(230f, 140f, 275f, 95f, 362f, 65f) }, 14f, 9f)
                drawRoad(Path().apply { moveTo(90f, -10f); cubicTo(115f, 90f, 145f, 145f, 180f, 185f); cubicTo(215f, 225f, 235f, 280f, 248f, 406f) }, 10f, 6f)

                val route = Path().apply { moveTo(36f, 286f); cubicTo(100f, 250f, 145f, 215f, 180f, 185f); cubicTo(225f, 145f, 265f, 110f, 318f, 82f) }
                drawPath(route, Color.White, style = Stroke(9f, cap = StrokeCap.Round))
                drawPath(route, TravelMode.MOTORCYCLE.color, style = Stroke(5f, cap = StrokeCap.Round))
            }
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(shape = CircleShape, color = Color.White, border = BorderStroke(1.dp, WaySyncColors.Border)) {
                Text(
                    text = "Khopoli Chai Stop",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = WaySyncColors.Text,
                )
            }
            Box(
                modifier = Modifier.size(56.dp).background(WaySyncColors.Sync.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(38.dp).background(WaySyncColors.Sync, CircleShape).border(3.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Flag, null, Modifier.size(20.dp), tint = Color.White)
                }
            }
        }
        EtaPillChip(TravelMode.MOTORCYCLE.color, "10:42 AM", Modifier.align(Alignment.BottomStart).offset(x = 24.dp, y = -maxHeight * 0.28f))
        EtaPillChip(TravelMode.CAR.color, "10:48 AM", Modifier.align(Alignment.BottomEnd).offset(x = -24.dp, y = -maxHeight * 0.36f))
    }
}

@Composable
private fun EtaPillChip(dotColor: Color, text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color.White,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(dotColor, CircleShape))
            Text(text, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
        }
    }
}

@Composable
private fun GraphicAvatar(initials: String, fill: Color, ring: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(40.dp).background(fill, CircleShape).border(3.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DestinationPin(modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            scale(size.width / 48f, size.height / 48f, pivot = Offset.Zero) {
                drawCircle(WaySyncColors.Text.copy(alpha = 0.12f), 18f, Offset(24f, 26f))
                val pin = Path().apply {
                    moveTo(24f, 0f)
                    cubicTo(14f, 0f, 6f, 8f, 6f, 18f)
                    cubicTo(6f, 29f, 24f, 40f, 24f, 40f)
                    cubicTo(24f, 40f, 42f, 29f, 42f, 18f)
                    cubicTo(42f, 8f, 34f, 0f, 24f, 0f)
                    close()
                }
                drawPath(pin, WaySyncColors.Text)
                drawPath(pin, Color.White, style = Stroke(2f))
            }
        }
        Icon(Icons.Rounded.Flag, null, Modifier.offset(y = (-6).dp).size(18.dp), tint = Color.White)
    }
}

private fun DrawScope.drawBaseLandscape(park1: Path, park2: Path, water: Path) {
    drawPath(park1, WaySyncColors.Park)
    drawPath(park2, WaySyncColors.Park)
    drawPath(water, WaySyncColors.Water)
}

private fun DrawScope.drawRoad(path: Path, casingWidth: Float, innerWidth: Float) {
    drawPath(path, WaySyncColors.RoadCasing, style = Stroke(casingWidth, cap = StrokeCap.Round))
    drawPath(path, Color.White, style = Stroke(innerWidth, cap = StrokeCap.Round))
}
