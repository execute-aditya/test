package com.waysync.app.core.designsystem

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.waysync.app.core.data.FakeWaySyncRepository
import com.waysync.app.core.data.InMemorySessionStorage
import com.waysync.app.core.data.SessionState
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.TripStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WaySyncComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun liveMapMarkersReceiveTouches() {
        val session = InMemorySessionStorage(
            SessionState(isSignedIn = true, name = "Aditya"),
        )
        val trip = FakeWaySyncRepository(sessionStorage = session).trips.value.first { it.status == TripStatus.ACTIVE }
        var selection = ""
        compose.setContent {
            WaySyncTheme {
                WaySyncStylizedMap(
                    routes = trip.selectedRoutes, members = trip.members, destination = trip.destination,
                    onMemberClick = { selection = it.user.name }, syncPoint = trip.activeSyncPoint,
                    onSyncPointClick = { selection = it.place.name },
                    onDestinationClick = { selection = trip.destination.name },
                )
            }
        }
        // Optional emulator artifact, captured before any press ripples appear.
        if (InstrumentationRegistry.getArguments().getString("captureMap") == "true") {
            val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(cache, "map.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        fun tap(label: String, expected: String) {
            compose.onNodeWithContentDescription(label).assertIsDisplayed().assertHasClickAction()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performTouchInput { click() }
            compose.runOnIdle { assertEquals(expected, selection) }
        }
        tap("Aditya, Motorcycle", "Aditya")
        tap("Rohan, Motorcycle", "Rohan")
        tap("Sneha, Car", "Sneha")
        tap("Imran, Car", "Imran")
        tap("Priya, Walking", "Priya")
        tap("Sync point, Khopoli Chai Stop", "Khopoli Chai Stop")
        tap("Destination, Tiger Point, Lonavala", "Tiger Point, Lonavala")
    }

    @Test fun controlsReflectSelectionAndButtonState() {
        var clicks = 0
        compose.setContent {
            WaySyncTheme {
                var tab by remember { mutableStateOf(WaySyncTab.HOME) }
                var bicycle by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxSize()) {
                    WaySyncTopBar("New trip", onBack = { clicks++ })
                    WaySyncCard {
                        TravelModeChip(TravelMode.BICYCLE, selected = bicycle, onClick = { bicycle = !bicycle })
                        ChipStatus.entries.forEach { StatusChip(it) }
                    }
                    WaySyncPrimaryButton("See route options", { clicks++ }, enabled = bicycle)
                    WaySyncSecondaryButton("Join group", { clicks++ })
                    WaySyncBottomBar(tab, { tab = it })
                }
            }
        }
        compose.onNodeWithText("See route options").assertIsNotEnabled().assertHeightIsEqualTo(52.dp)
        compose.onNodeWithText("Bicycle").performClick().assertIsSelected()
        compose.onNodeWithText("See route options").assertIsEnabled().performClick()
        compose.onNodeWithText("Join group").assertHeightIsEqualTo(52.dp).performClick()
        compose.onNodeWithContentDescription("Go back").performClick()
        listOf("Live", "On time", "Arrived", "Running late").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        listOf("Home", "Map", "Groups", "Profile").forEach {
            compose.onNodeWithText(it).performClick().assertIsSelected()
        }
        compose.runOnIdle { assertEquals(3, clicks) }
    }
}
