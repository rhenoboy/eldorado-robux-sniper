package com.mayankforge.robuxsniper

import android.app.Application
import android.content.Context
import com.mayankforge.robuxsniper.core.EldoradoClient
import com.mayankforge.robuxsniper.core.OfferSource
import com.mayankforge.robuxsniper.data.SettingsStore
import com.mayankforge.robuxsniper.data.SniperDatabase
import com.mayankforge.robuxsniper.notify.Notifier
import com.mayankforge.robuxsniper.scan.ScanEngine
import com.mayankforge.robuxsniper.scan.ScannerController
import com.mayankforge.robuxsniper.system.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The app's single instances, created on first use. */
class AppContainer(
    context: Context,
    val database: SniperDatabase = SniperDatabase.open(context),
    val settings: SettingsStore = SettingsStore(context),
    source: OfferSource = EldoradoClient(currency = "EUR", appVersion = BuildConfig.VERSION_NAME),
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val device = DeviceStatus(context)
    val notifier = Notifier(context)
    val engine = ScanEngine(database, settings, source, notifier, device::isOnline)
    val controller = ScannerController(context, settings, engine, notifier)
}

open class RobuxSniperApp : Application() {
    val container by lazy { createContainer() }

    protected open fun createContainer() = AppContainer(this)
}
