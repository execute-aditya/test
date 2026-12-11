package com.waysync.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.waysync.app.core.data.SharedPreferencesSessionStorage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

class WaySyncFlowUiTest {
    private val clearSessionRule = object : ExternalResource() {
        override fun before() {
            ApplicationProvider.getApplicationContext<Context>()
                .getSharedPreferences(SharedPreferencesSessionStorage.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }

    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(clearSessionRule).around(compose)

    @Test
    fun onboardingAuthAndTopLevelTabsNavigateCleanly() {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Skip").performClick()

        compose.onNodeWithText("Welcome to WaySync").assertIsDisplayed()
        compose.onNodeWithContentDescription("Phone number").performTextReplacement("9876543210")
        compose.onNodeWithText("Send OTP").performClick()

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Enter the 6-digit code").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Enter the 6-digit code").assertIsDisplayed()
        compose.onNodeWithContentDescription("6-digit verification code").performTextReplacement("123456")
        compose.onNodeWithText("Verify").performClick()

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Set up your profile").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Groups").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Set up your profile").fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Test Rider")
            compose.onNodeWithText("Continue").performClick()
        }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Lonavala Sunday Run").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Lonavala Sunday Run").assertIsDisplayed()
        compose.onNodeWithText("Open live map").performClick()

        compose.onNodeWithText("Next: Khopoli Chai Stop").assertIsDisplayed()
        compose.onNodeWithText("Groups").performClick()
        compose.onNodeWithText("Sunday Riders Panvel").assertIsDisplayed()

        compose.onNodeWithText("Profile").performClick()
        compose.onNodeWithText("Privacy and location").assertIsDisplayed()
    }
}
