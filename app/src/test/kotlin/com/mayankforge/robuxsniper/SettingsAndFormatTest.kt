package com.mayankforge.robuxsniper

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.data.SettingsStore
import com.mayankforge.robuxsniper.ui.ChartPoint
import com.mayankforge.robuxsniper.ui.distanceText
import com.mayankforge.robuxsniper.ui.thin
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsAndFormatTest {
    @get:Rule val folder = TemporaryFolder()

    private fun <T> withStore(file: File, block: suspend (SettingsStore) -> T): T = runBlocking {
        val job = Job()
        val store = SettingsStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file })
        try { block(store) } finally { job.cancelAndJoin() }
    }

    @Test fun `settings survive a restart`() {
        val file = File(folder.root, "s.preferences_pb")
        val wanted = AppSettings(scanningEnabled = true, maxPrice = bd("0.0031"), intervalSeconds = 300, minQuantity = 5000,
            includeFee = true, orderQuantity = 2000, soundUri = "", vibrate = false, priceDropAlerts = false)
        withStore(file) { it.update { wanted } }
        assertEquals(wanted, withStore(file) { it.current() })
    }

    @Test fun `default target is the requested one`() =
        assertEquals("0.00250", withStore(File(folder.root, "d.preferences_pb")) { it.current() }.maxPrice.toPlainString())

    @Test fun `interval cannot go below the minimum`() {
        val saved = withStore(File(folder.root, "i.preferences_pb")) { it.update { s -> s.copy(intervalSeconds = 1) }; it.current() }
        assertEquals(60L, saved.intervalSeconds)
    }

    @Test fun `unit price never hides that it is above the target`() {
        assertEquals("€0.00250", formatUnitPrice(bd("0.0025")))
        assertEquals("€0.002501", formatUnitPrice(bd("0.002501")))
    }

    @Test fun `typed numbers accept comma and dot`() {
        assertEquals(0, parseDecimal("0,0025")!!.compareTo(bd("0.0025")))
        assertEquals(10_000L, parseQuantity("10.000"))
        listOf("", "abc", "-1", "1e5", "0.0.1").forEach { assertNull(it, parseDecimal(it)) }
    }

    @Test fun `distance to target`() {
        assertEquals("per Robux, 20% above your target", distanceText(bd("0.0030"), bd("0.0025")))
        assertEquals("per Robux. With the fee it is €0.00300, 20% above your target", distanceText(bd("0.0030"), bd("0.0025"), withFee = true))
        assertEquals("per Robux, 4% below your target", distanceText(bd("0.0024"), bd("0.0025")))
    }

    @Test fun `thinning a long chart keeps the lowest price`() {
        val points = (0L..5_000L).map { ChartPoint(it, if (it == 2_345L) bd("0.0011") else bd("0.0040")) }
        val thinned = thin(points)
        assertTrue(thinned.size <= 301)
        assertEquals(bd("0.0011"), thinned.minOf { it.price })
    }
}
