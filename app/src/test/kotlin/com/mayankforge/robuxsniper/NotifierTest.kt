package com.mayankforge.robuxsniper

import android.app.NotificationManager
import android.content.Intent
import com.mayankforge.robuxsniper.core.AlertKind
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class NotifierTest {
    private val notifier get() = testApp.container.notifier
    private val manager get() = testApp.getSystemService(NotificationManager::class.java)

    private fun alert(id: String, price: String = "0.0024", kind: AlertKind = AlertKind.NEW_DEAL, url: String? = "https://www.eldorado.gg/buy-robux/og/$id") =
        AlertEntity(listingId = id, kind = kind, price = bd(price), previousPrice = bd("0.0030"), target = bd("0.0025"),
            seller = "TopSeller", available = 25_000, url = url, at = 1L, pending = true)

    @Test fun `nothing is posted without permission`() {
        assertFalse(notifier.canPost())
        assertTrue(notifier.postAlerts(listOf(alert("a")), AppSettings()).isEmpty())
        assertTrue(posted.isEmpty())
    }

    @Test fun `deal shows price stock and seller and opens the listing`() {
        allowNotifications()
        notifier.postAlerts(listOf(alert("a")), AppSettings())
        val n = posted.single()
        assertEquals("New deal: €0.00240 per Robux", n.extras.getString("android.title"))
        assertEquals("25,000 in stock, Seller TopSeller", n.extras.getCharSequence("android.text").toString())
        assertEquals("a", shadowOf(n.contentIntent).savedIntent.getStringExtra(MainActivity.EXTRA_LISTING_ID))
        val open = shadowOf(n.actions.single().actionIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, open.action)
        assertEquals("https://www.eldorado.gg/buy-robux/og/a", open.dataString)
    }

    @Test fun `untrusted link gets no open button`() {
        allowNotifications()
        notifier.postAlerts(listOf(alert("a", url = "https://evil.example/")), AppSettings())
        assertNull(posted.single().actions)
    }

    @Test fun `each alert type can be switched off`() {
        allowNotifications()
        val both = listOf(alert("a"), alert("b", kind = AlertKind.PRICE_DROP))
        assertEquals(listOf("b"), notifier.postAlerts(both, AppSettings(newDealAlerts = false)).map { it.listingId })
        assertEquals(listOf("a"), notifier.postAlerts(both, AppSettings(priceDropAlerts = false)).map { it.listingId })
    }

    @Test fun `many deals become five notifications and a summary`() {
        allowNotifications()
        notifier.postAlerts((1..9).map { alert("o$it", "0.002$it") }, AppSettings())
        assertEquals(6, posted.size)
        assertTrue(posted.any { it.extras.getString("android.title") == "9 Robux deals" })
    }

    @Test fun `changing sound or vibration switches to a matching channel`() {
        val loud = AppSettings()
        val silent = AppSettings(soundUri = "", vibrate = false)
        assertNotEquals(notifier.channelId(AlertKind.NEW_DEAL, loud), notifier.channelId(AlertKind.NEW_DEAL, silent))
        notifier.ensureAlertChannels(loud)
        notifier.ensureAlertChannels(silent)
        val channels = manager.notificationChannels.filter { it.id.startsWith("deals_") || it.id.startsWith("drops_") }
        assertEquals(2, channels.size)
        channels.forEach { assertNull(it.sound); assertFalse(it.shouldVibrate()) }
    }
}
