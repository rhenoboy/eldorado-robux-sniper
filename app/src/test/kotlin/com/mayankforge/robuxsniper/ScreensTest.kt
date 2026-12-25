package com.mayankforge.robuxsniper

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.mayankforge.robuxsniper.core.AlertKind
import com.mayankforge.robuxsniper.core.Change
import com.mayankforge.robuxsniper.core.DealDetector
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.core.PriceCalculator
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.data.ListingEntity
import com.mayankforge.robuxsniper.data.MarketPoint
import com.mayankforge.robuxsniper.data.PricePoint
import com.mayankforge.robuxsniper.data.ScanState
import com.mayankforge.robuxsniper.scan.PauseReason
import com.mayankforge.robuxsniper.system.BackgroundLimits
import com.mayankforge.robuxsniper.ui.AlertsScreen
import com.mayankforge.robuxsniper.ui.DashboardScreen
import com.mayankforge.robuxsniper.ui.DealsScreen
import com.mayankforge.robuxsniper.ui.DetailsScreen
import com.mayankforge.robuxsniper.ui.HistoryRange
import com.mayankforge.robuxsniper.ui.HistoryScreen
import com.mayankforge.robuxsniper.ui.ListingItem
import com.mayankforge.robuxsniper.ui.ScannerMode
import com.mayankforge.robuxsniper.ui.SettingsScreen
import com.mayankforge.robuxsniper.ui.SniperTheme
import com.mayankforge.robuxsniper.ui.UiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders every screen with sample data and saves a picture in app/build/screenshots for review. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, qualifiers = "w392dp-h850dp-xhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val now = System.currentTimeMillis()
    private val settings = AppSettings()

    private fun listing(id: String, seller: String, price: String, previous: String? = null, stock: Long = 25_000) = ListingEntity(
        id, seller, bd(price), null, "EUR", bd(price) * bd("1.17"), stock, 1_000, "Minute20", "https://www.eldorado.gg/buy-robux/og/$id",
        null, if (id == "c") "LoginMethod" else "GamePass", emptyList(), "Sample notes.\n\nThe 30% Roblox fee is not covered. Robux stay pending for 5 days.", true, 3_821, bd("99.5"),
        now - 7_200_000, now - 12_000, now - 600_000, previous?.let(::bd), if (previous == null) Change.NEW else if (bd(previous) > bd(price)) Change.PRICE_DROP else Change.PRICE_RISE, null, true,
    )

    private fun items(vararg listings: ListingEntity) = listings.map {
        ListingItem(it, DealDetector.verdict(it.toOffer(), settings.rules), PriceCalculator.estimate(it.toOffer(), 1_000, settings.fee))
    }

    private val sample = UiState(
        loaded = true, settings = settings.copy(scanningEnabled = true, termsAccepted = true), mode = ScannerMode.LIVE,
        listings = items(
            listing("a", "SampleSeller01", "0.00241", "0.00310"), listing("b", "SampleSeller02", "0.00249"), listing("c", "SampleSeller03", "0.00288"),
            listing("d", "SampleSellerWithAVeryLongName04", "0.00305", "0.00299", 1_250_000), listing("e", "SampleSeller05", "0.00312"), listing("f", "SampleSeller06", "0.00330"),
            listing("g", "SampleSeller07", "0.00352"), listing("h", "SampleSeller08", "0.00371"),
        ),
        scan = ScanState(lastAttemptAt = now - 12_000, lastSuccessAt = now - 12_000, listings = 8),
    )

    private fun show(name: String, content: @Composable () -> Unit) {
        compose.setContent { SniperTheme { Surface { Box(androidx.compose.ui.Modifier.fillMaxSize()) { content() } } } }
        save(name)
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(picture)) }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dashboard(name: String, state: UiState, onStart: () -> Unit = {}) = show(name) { DashboardScreen(state, onStart, {}, {}, {}, {}, {}, {}, {}) }

    @Test fun dashboardLive() {
        dashboard("1-dashboard-live", sample)
        compose.onNodeWithText("€0.00241").assertIsDisplayed()
        compose.onNodeWithText("STOP SCANNING").assertIsDisplayed()
    }

    @Test fun dashboardFirstRun() {
        var started = 0
        dashboard("1-dashboard-empty", UiState(loaded = true)) { started++ }
        compose.onNodeWithText("START SCANNING").performClick()
        assertEquals(1, started)
    }

    @Test fun dashboardProblems() {
        dashboard("1-dashboard-problems", sample.copy(
            mode = ScannerMode.BACKGROUND, pause = PauseReason.TIME_LIMIT, canNotify = false, limits = BackgroundLimits(batteryOptimized = true),
            scan = sample.scan.copy(errorKind = FailureKind.RATE_LIMITED, errorDetail = "Eldorado asked for fewer requests (HTTP 429)", retryAt = now + 120_000, lastSuccessAt = now - 900_000),
        ))
        compose.onNodeWithText("Live scanning is paused").performScrollTo().assertIsDisplayed()
    }

    @Test fun deals() {
        show("2-deals") { DealsScreen(sample, {}, {}) }
        compose.onNodeWithText("Deals (2)").assertIsDisplayed()
        compose.onNodeWithText("All listings (8)").performClick()
        save("2-deals-all")
        compose.onNodeWithText("SampleSeller03").assertIsDisplayed()
    }

    @Test fun details() {
        val points = listOf("0.00340" to 110L, "0.00310" to 70L, "0.00241" to 10L).map { (p, m) -> PricePoint(listingId = "a", price = bd(p), at = now - m * 60_000) }
        show("3-details") { DetailsScreen(sample.listings.first().listing, true, points, settings, {}, {}) }
        compose.onNodeWithText("Estimated final price").performScrollTo()
        save("3-details-cost")
        // 2.41 + 8% + $0.30 at 1/1.17
        compose.onNodeWithText("€2.86").assertIsDisplayed()
        compose.onNode(hasText("Robux to buy")).performTextReplacement("10")
        compose.onNodeWithText("Adjusted to 1,000, the seller's minimum.").assertIsDisplayed()
        compose.onNodeWithText("Price of this listing").performScrollTo()
        save("3-details-history")
    }

    @Test fun priceHistory() {
        val prices = listOf("0.00345", "0.00345", "0.00338", "0.00330", "0.00330", "0.00342", "0.00310", "0.00288", "0.00295", "0.00310", "0.00305", "0.00241")
        val points = (0 until 96).filter { it !in 40..52 }.map { MarketPoint(now - (96 - it) * 900_000L, bd(prices[it / 8]), 120, 0) }
        show("4-price-history") { HistoryScreen(points, HistoryRange.DAY, settings.maxPrice, {}, now = now) }
    }

    @Test fun priceHistoryEmpty() = show("4-price-history-empty") { HistoryScreen(emptyList(), HistoryRange.DAY, settings.maxPrice, {}) }

    @Test fun settings() {
        var saved = settings
        show("5-settings") { SettingsScreen(sample, "Phone default", { saved = it(saved) }, {}, {}, {}, {}, {}) }
        compose.onNodeWithText("Maximum price per Robux, in euro").performTextReplacement("0,0031")
        compose.onNodeWithText("Save").performClick()
        assertEquals(0, saved.maxPrice.compareTo(bd("0.0031")))
        compose.onNodeWithText("Send a test").performScrollTo()
        save("5-settings-notifications")
    }

    @Test fun alerts() {
        val alerts = sample.listings.take(3).mapIndexed { i, it ->
            AlertEntity(i + 1L, it.listing.id, if (i == 0) AlertKind.PRICE_DROP else AlertKind.NEW_DEAL, it.listing.price, bd("0.0031"), settings.maxPrice,
                it.listing.seller, 25_000, it.listing.url, now - i * 3_600_000L, pending = false, notified = i != 1)
        }
        show("6-notification-history") { AlertsScreen(alerts, {}, {}) }
        compose.onNodeWithText("Saved without a notification").assertIsDisplayed()
    }
}
