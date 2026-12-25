package com.mayankforge.robuxsniper

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.mayankforge.robuxsniper.scan.ScannerService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Uses the real activity, navigation, database and scanner. Only the network answer is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, qualifiers = "w392dp-h850dp-xhdpi")
class AppFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) = compose.onNode(hasText(text) and hasClickAction()).performClick()

    @Test fun `check now fills the deals list and opens a listing`() {
        testApp.source.next = success(offer("a", "0.0024", seller = "CheapSeller"), offer("b", "0.0040"))
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("No prices yet")
            tap("CHECK NOW")
            waitFor("€0.00240")
            tap("Deals")
            waitFor("CheapSeller")
            compose.onNodeWithText("Deals (1)").assertIsDisplayed()
            compose.onNodeWithText("CheapSeller").performClick()
            waitFor("Listing details")
            tap("Open on Eldorado")
            assertEquals("https://www.eldorado.gg/buy-robux/og/a", shadowOf(testApp).nextStartedActivity.dataString)
        }
    }

    @Test fun `first start explains the terms before anything is scheduled`() {
        allowNotifications()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("START SCANNING")
            tap("START SCANNING")
            waitFor("Before you start")
            assertNull(shadowOf(testApp).peekNextStartedService())
            tap("Start scanning")
            waitFor("STOP SCANNING")
            assertEquals(ScannerService::class.java.name, shadowOf(testApp).nextStartedService.component!!.className)
            assertTrue(runBlocking { testApp.container.settings.settings.first() }.termsAccepted)
        }
    }

    @Test fun `notification tap opens its listing`() {
        runBlocking { testApp.source.next = success(offer("a", "0.0024", seller = "CheapSeller")); testApp.container.engine.scan() }
        val intent = Intent(testApp, MainActivity::class.java).putExtra(MainActivity.EXTRA_LISTING_ID, "a")
        ActivityScenario.launch<MainActivity>(intent).use { waitFor("Listing details"); waitFor("CheapSeller") }
    }
}
