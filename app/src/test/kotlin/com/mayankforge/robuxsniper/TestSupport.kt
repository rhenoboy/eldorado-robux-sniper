package com.mayankforge.robuxsniper

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.mayankforge.robuxsniper.core.FetchResult
import com.mayankforge.robuxsniper.core.Offer
import com.mayankforge.robuxsniper.core.OfferSource
import com.mayankforge.robuxsniper.data.SettingsStore
import com.mayankforge.robuxsniper.data.SniperDatabase
import java.io.File
import java.math.BigDecimal
import java.util.UUID
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

fun bd(value: String) = BigDecimal(value)

fun offer(id: String, price: String, currency: String = "EUR", available: Long? = 25_000, min: Long? = 1_000, seller: String? = "seller-$id") = Offer(
    id = id, seller = seller, pricePerRobux = bd(price), discountedPricePerRobux = null, currency = currency,
    pricePerRobuxUsd = bd(price) * bd("1.17"), availableQuantity = available, minQuantity = min, deliveryTime = "Minute20",
    url = "https://www.eldorado.gg/buy-robux/og/$id", deliveryMethod = "GamePass",
)

fun success(vararg offers: Offer, complete: Boolean = true, pageFailure: FetchResult.Failure? = null) =
    FetchResult.Success(offers.toList(), 0, complete, pageFailure)

/** Stands in for the network only. Everything behind it is the real app. */
class FakeSource : OfferSource {
    var next: FetchResult = success(offer("a", "0.0040"))
    var calls = 0
    override suspend fun fetchOffers(): FetchResult { calls++; return next }
}

class TestApp : RobuxSniperApp() {
    val source = FakeSource()
    override fun createContainer(): AppContainer {
        connectToInternet()
        WorkManagerTestInitHelper.initializeTestWorkManager(this, Configuration.Builder().build())
        return AppContainer(this, memoryDatabase(this), temporarySettings(this), source)
    }
}

/** Robolectric's network has no internet capability by default, which the app rightly reads as offline. */
private fun Context.connectToInternet() {
    val manager = getSystemService(ConnectivityManager::class.java)
    val capabilities = ShadowNetworkCapabilities.newInstance()
    shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
}

fun memoryDatabase(context: Context) =
    Room.inMemoryDatabaseBuilder(context, SniperDatabase::class.java).allowMainThreadQueries().build()

fun temporarySettings(context: Context): SettingsStore {
    val file = File(context.cacheDir, "settings-${UUID.randomUUID()}.preferences_pb")
    return SettingsStore(PreferenceDataStoreFactory.create { file })
}

val testApp: TestApp get() = ApplicationProvider.getApplicationContext()

fun allowNotifications(app: Application = testApp) = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

val posted get() = shadowOf(testApp.getSystemService(NotificationManager::class.java)).allNotifications
