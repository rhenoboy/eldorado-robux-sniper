package com.mayankforge.robuxsniper

import com.mayankforge.robuxsniper.core.AlertKind
import com.mayankforge.robuxsniper.core.BackoffPolicy
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.core.FetchResult
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.scan.ScanEngine
import com.mayankforge.robuxsniper.scan.ScanOutcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class ScanEngineTest {
    private val app get() = testApp
    private val source get() = app.source
    private val dao get() = app.container.database.dao()
    private var now = 1_800_000_000_000L
    private var online = true
    private val engine by lazy { newEngine() }

    private fun newEngine() = ScanEngine(
        app.container.database, app.container.settings, source, app.container.notifier, { online }, { now }, BackoffPolicy { 0.0 },
    )

    @Before fun setUp() {
        allowNotifications()
        runBlocking { app.container.settings.update { it.copy(intervalSeconds = 60) } }
    }

    @After fun close() = app.container.database.close()

    private fun scan(vararg offers: com.mayankforge.robuxsniper.core.Offer): ScanOutcome {
        source.next = success(*offers)
        return scan()
    }

    private fun scan(): ScanOutcome = runBlocking { now += 60_000; engine.scan() }
    private fun alerts() = runBlocking { dao.alerts().first() }
    private fun active() = runBlocking { dao.activeListings().first() }
    private fun state() = runBlocking { dao.currentScanState()!! }
    private fun dealNotifications() = posted.filter { it.channelId.startsWith("deals_") || it.channelId.startsWith("drops_") }

    @Test fun `qualifying listing is saved and notified once`() {
        assertEquals(ScanOutcome.Done(2, 1), scan(offer("a", "0.0024"), offer("b", "0.0040")))
        assertEquals(1, dealNotifications().size)
        scan(offer("a", "0.0024"), offer("b", "0.0040"))
        assertEquals(1, alerts().size)
        assertTrue(alerts().single().notified)
    }

    @Test fun `price drop into range alerts with the previous price`() {
        scan(offer("a", "0.0030"))
        scan(offer("a", "0.0022"))
        val alert = alerts().single()
        assertEquals(AlertKind.PRICE_DROP, alert.kind)
        assertEquals(0, alert.previousPrice!!.compareTo(bd("0.0030")))
    }

    @Test fun `no second alert after the app restarts`() {
        scan(offer("a", "0.0024"))
        runBlocking { now += 60_000; newEngine().scan() }
        assertEquals(1, alerts().size)
    }

    @Test fun `clearing the history does not repeat old alerts`() {
        scan(offer("a", "0.0024"))
        runBlocking { dao.clearAlerts() }
        scan(offer("a", "0.0024"))
        assertTrue(alerts().isEmpty())
    }

    @Test fun `alert saved before a crash is delivered by the next scan`() {
        runBlocking {
            dao.insertAlerts(listOf(AlertEntity(listingId = "x", kind = AlertKind.NEW_DEAL, price = bd("0.0020"), previousPrice = null,
                target = bd("0.0025"), seller = null, available = null, url = null, at = now, pending = true)))
        }
        scan(offer("a", "0.0040"))
        assertTrue(alerts().single().notified)
        assertEquals(1, dealNotifications().size)
    }

    @Test fun `disabled notifications still save the alert`() {
        runBlocking { app.container.settings.update { it.copy(notificationsEnabled = false) } }
        scan(offer("a", "0.0024"))
        assertFalse(alerts().single().notified)
        assertFalse(alerts().single().pending)
        assertTrue(dealNotifications().isEmpty())
    }

    @Test fun `listing missing from a complete scan is no longer active`() {
        scan(offer("a", "0.0030"), offer("b", "0.0040"))
        scan(offer("b", "0.0040"))
        assertEquals(listOf("b"), active().map { it.id })
    }

    @Test fun `listing missing from a partial scan stays active`() {
        scan(offer("a", "0.0030"), offer("b", "0.0040"))
        source.next = success(offer("b", "0.0040"), complete = false)
        scan()
        assertEquals(2, active().size)
    }

    @Test fun `price history records only changes`() {
        scan(offer("a", "0.0040")); scan(offer("a", "0.0040")); scan(offer("a", "0.0035"))
        assertEquals(listOf("0.0040", "0.0035"), runBlocking { dao.pricePoints("a").first() }.map { it.price.toPlainString() })
    }

    @Test fun `login listing does not set the market price`() {
        scan(offer("login", "0.0020").copy(deliveryMethod = "LoginMethod"), offer("a", "0.0040"))
        assertEquals(0, runBlocking { dao.marketPoints(0).first() }.single().lowestPrice.compareTo(bd("0.0040")))
        assertTrue(alerts().isEmpty())
    }

    @Test fun `failure keeps earlier listings and backs off`() {
        scan(offer("a", "0.0030"))
        source.next = FetchResult.Failure(FailureKind.SERVER, "down")
        scan()
        assertEquals(1, active().size)
        assertEquals(1, state().failures)
        now += 60_000
        runBlocking { engine.scan() }
        assertEquals(2, state().failures)
        assertEquals(now + 120_000, state().retryAt)
    }

    @Test fun `rate limit pause also applies to a manual check`() {
        source.next = FetchResult.Failure(FailureKind.RATE_LIMITED, "slow down", retryAfterSeconds = 600)
        scan()
        val calls = source.calls
        assertTrue(scan() is ScanOutcome.TooSoon)
        assertEquals(calls, source.calls)
        now += 600_000
        source.next = success(offer("a", "0.0030"))
        assertTrue(runBlocking { engine.scan() } is ScanOutcome.Done)
        assertNull(state().errorKind)
    }

    @Test fun `two quick checks send one request`() = runBlocking {
        engine.scan()
        assertTrue(engine.scan() is ScanOutcome.TooSoon)
        assertEquals(1, source.calls)
    }

    @Test fun `offline phone sends no request and does not lengthen the back-off`() {
        online = false
        assertEquals(FailureKind.OFFLINE, (scan() as ScanOutcome.Failed).kind)
        assertEquals(0, source.calls)
        assertEquals(0, state().failures)
    }

    @Test fun `prices in another currency are refused with an explanation`() {
        val outcome = scan(offer("a", "0.0010", currency = "USD")) as ScanOutcome.Failed
        assertTrue(outcome.detail.contains("USD"))
        assertTrue(alerts().isEmpty())
    }

    @Test fun `third refusal in a row counts as blocked`() {
        source.next = FetchResult.Failure(FailureKind.BLOCKED, "refused")
        repeat(3) {
            assertFalse(runBlocking { engine.isPersistentlyBlocked() })
            now += 3 * 3_600_000
            scan()
        }
        assertTrue(runBlocking { engine.isPersistentlyBlocked() })
    }

    @Test fun `rate limit on a later page keeps the results and slows down`() {
        source.next = success(offer("a", "0.0030"), complete = false, pageFailure = FetchResult.Failure(FailureKind.RATE_LIMITED, "slow", 300))
        assertTrue(scan() is ScanOutcome.Done)
        assertEquals(1, active().size)
        assertEquals(now + 300_000, state().retryAt)
    }
}
