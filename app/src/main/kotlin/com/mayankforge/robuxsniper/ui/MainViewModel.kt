package com.mayankforge.robuxsniper.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mayankforge.robuxsniper.AppContainer
import com.mayankforge.robuxsniper.core.DealDetector
import com.mayankforge.robuxsniper.core.Estimate
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.core.PriceCalculator
import com.mayankforge.robuxsniper.core.Verdict
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.data.ListingEntity
import com.mayankforge.robuxsniper.data.MarketPoint
import com.mayankforge.robuxsniper.data.PricePoint
import com.mayankforge.robuxsniper.data.ScanState
import com.mayankforge.robuxsniper.formatDuration
import com.mayankforge.robuxsniper.scan.PauseReason
import com.mayankforge.robuxsniper.scan.ScanOutcome
import com.mayankforge.robuxsniper.system.BackgroundLimits
import java.math.BigDecimal
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ScannerMode { LIVE, BACKGROUND, STOPPED }

@Immutable
data class ListingItem(val listing: ListingEntity, val verdict: Verdict, val estimate: Estimate?) {
    val qualifies get() = verdict == Verdict.QUALIFIES

    /** The price that is held against the target: with the payment fee if the user chose so. */
    fun comparedPrice(settings: AppSettings): BigDecimal =
        if (settings.includeFee) estimate?.finalPricePerRobux ?: listing.price else listing.price
}

@Immutable
data class UiState(
    val loaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    /** Every active EUR listing, cheapest first. */
    val listings: List<ListingItem> = emptyList(),
    val scan: ScanState = ScanState(),
    val alerts: List<AlertEntity> = emptyList(),
    val mode: ScannerMode = ScannerMode.STOPPED,
    val pause: PauseReason? = null,
    val scanning: Boolean = false,
    val online: Boolean = true,
    val limits: BackgroundLimits = BackgroundLimits(),
    val canNotify: Boolean = true,
) {
    val deals get() = listings.filter { it.qualifies }
    /** Listings that pass every filter, by the price that counts for the target. */
    val candidates get() = listings.filter { it.verdict.passesFilters }.sortedBy { it.comparedPrice(settings) }
    val cheapest get() = candidates.firstOrNull()
    val blockedForGood get() = mode == ScannerMode.STOPPED && scan.errorKind == FailureKind.BLOCKED
}

private data class Runtime(val live: Boolean, val pause: PauseReason?, val scanning: Boolean, val online: Boolean)
private data class Phone(val limits: BackgroundLimits, val canNotify: Boolean)

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val dao = container.database.dao()
    private val phone = MutableStateFlow(readPhone())
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val runtime = combine(
        container.controller.live, container.controller.paused, container.engine.scanning, container.device.online, ::Runtime,
    )
    private val items = combine(dao.activeListings(), container.settings.settings) { listings, settings ->
        settings to listings.sortedBy { it.price }.map { listing ->
            val offer = listing.toOffer()
            ListingItem(
                listing,
                DealDetector.verdict(offer, settings.rules),
                PriceCalculator.estimate(offer, settings.orderQuantity, settings.fee),
            )
        }
    }

    val state: StateFlow<UiState> =
        combine(items, dao.scanState(), dao.alerts(), runtime, phone) { (settings, items), scan, alerts, run, phone ->
            UiState(
                loaded = true,
                settings = settings,
                listings = items,
                scan = scan ?: ScanState(),
                alerts = alerts,
                mode = when {
                    !settings.scanningEnabled -> ScannerMode.STOPPED
                    run.live -> ScannerMode.LIVE
                    else -> ScannerMode.BACKGROUND
                },
                pause = run.pause,
                scanning = run.scanning,
                online = run.online,
                limits = phone.limits,
                canNotify = phone.canNotify,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    fun listing(id: String): Flow<ListingEntity?> = dao.listing(id)
    fun pricePoints(id: String): Flow<List<PricePoint>> = dao.pricePoints(id)
    fun marketPoints(hours: Long): Flow<List<MarketPoint>> =
        dao.marketPoints(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(hours))

    fun startScanning() = viewModelScope.launch { container.controller.start() }
    fun stopScanning() = viewModelScope.launch { container.controller.stop() }

    /** Called when the app comes to the front: Android allows live scanning to start again from here. */
    fun onAppVisible() {
        refreshPhone()
        viewModelScope.launch { container.controller.resumeIfNeeded() }
    }

    fun refreshPhone() {
        phone.value = readPhone()
    }

    fun checkNow() = viewModelScope.launch {
        val message = when (val outcome = container.engine.scan()) {
            is ScanOutcome.Done -> when (outcome.alerts) {
                0 -> "Checked ${outcome.listings} listings. No new deals."
                1 -> "Checked ${outcome.listings} listings. 1 new alert."
                else -> "Checked ${outcome.listings} listings. ${outcome.alerts} new alerts."
            }
            is ScanOutcome.Failed -> "${outcome.detail}."
            is ScanOutcome.TooSoon -> "You can check again in ${formatDuration(outcome.waitMs / 1_000 + 1)}."
        }
        _messages.send(message)
    }

    fun update(change: (AppSettings) -> AppSettings) = viewModelScope.launch { container.settings.update(change) }

    fun sendTestNotification() = viewModelScope.launch {
        if (!container.notifier.postTest(container.settings.current())) {
            _messages.send("Android is blocking notifications for this app. Allow them in the system settings.")
        }
    }

    fun clearAlerts() = viewModelScope.launch { dao.clearAlerts() }

    private fun readPhone() = Phone(container.device.backgroundLimits(), container.notifier.canPost())
}
