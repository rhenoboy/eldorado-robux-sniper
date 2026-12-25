package com.mayankforge.robuxsniper.scan

import androidx.room.withTransaction
import com.mayankforge.robuxsniper.core.BackoffPolicy
import com.mayankforge.robuxsniper.core.Change
import com.mayankforge.robuxsniper.core.DealDetector
import com.mayankforge.robuxsniper.core.EvaluatedOffer
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.core.FetchResult
import com.mayankforge.robuxsniper.core.KnownListing
import com.mayankforge.robuxsniper.core.OfferSource
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.data.ListingEntity
import com.mayankforge.robuxsniper.data.MarketPoint
import com.mayankforge.robuxsniper.data.PricePoint
import com.mayankforge.robuxsniper.data.ScanState
import com.mayankforge.robuxsniper.data.SettingsStore
import com.mayankforge.robuxsniper.data.SniperDatabase
import com.mayankforge.robuxsniper.notify.Notifier
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ScanOutcome {
    data class Done(val listings: Int, val alerts: Int) : ScanOutcome
    data class Failed(val kind: FailureKind, val detail: String) : ScanOutcome

    /** No request was sent: Eldorado asked for a pause, or the previous check was moments ago. */
    data class TooSoon(val waitMs: Long) : ScanOutcome
}

/** Runs one scan at a time, whoever asks for it, and saves its result in a single transaction. */
class ScanEngine(
    private val database: SniperDatabase,
    private val settings: SettingsStore,
    private val source: OfferSource,
    private val notifier: Notifier,
    private val isOnline: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val backoff: BackoffPolicy = BackoffPolicy(),
) {
    private val dao = database.dao()
    private val mutex = Mutex()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    suspend fun scan(): ScanOutcome = mutex.withLock {
        val state = dao.currentScanState() ?: ScanState()
        val now = clock()
        val wait = waitBeforeRequest(state, now)
        if (wait > 0) return ScanOutcome.TooSoon(wait)

        _scanning.value = true
        try {
            deliverPending(settings.current())
            if (!isOnline()) {
                return recordFailure(state, FetchResult.Failure(FailureKind.OFFLINE, "Your phone is offline"))
            }
            when (val result = source.fetchOffers()) {
                is FetchResult.Failure -> recordFailure(state, result)
                is FetchResult.Success -> recordSuccess(state, result)
            }
        } finally {
            _scanning.value = false
        }
    }

    /** Milliseconds the automatic scanner should wait after a scan. */
    suspend fun nextAutomaticDelay(): Long {
        val state = dao.currentScanState() ?: return 0
        val interval = TimeUnit.SECONDS.toMillis(settings.current().intervalSeconds)
        val due = maxOf(state.lastAttemptAt + interval, state.retryAt)
        return (due - clock()).coerceIn(MIN_GAP_MS, MAX_WAIT_MS)
    }

    /** True when Eldorado keeps refusing access. The scanner then stops instead of insisting. */
    suspend fun isPersistentlyBlocked(): Boolean =
        dao.currentScanState()?.let { it.errorKind == FailureKind.BLOCKED && it.failures >= BLOCKED_LIMIT } ?: false

    suspend fun resetFailures() {
        dao.currentScanState()?.let { dao.saveScanState(it.copy(failures = 0)) }
    }

    private fun waitBeforeRequest(state: ScanState, now: Long): Long {
        if (state.lastAttemptAt > now) return 0 // the phone's clock was moved back
        val gap = state.lastAttemptAt + MIN_GAP_MS - now
        val pause = if (state.errorKind in respectPause) state.retryAt - now else 0
        return maxOf(gap, pause).coerceIn(0, MAX_WAIT_MS)
    }

    private suspend fun recordFailure(before: ScanState, failure: FetchResult.Failure): ScanOutcome {
        // Being offline says nothing about Eldorado, so it does not lengthen the back-off.
        val failures = if (failure.kind == FailureKind.OFFLINE) before.failures else before.failures + 1
        dao.saveScanState(withFailure(before, failure, failures, clock()))
        return ScanOutcome.Failed(failure.kind, failure.detail)
    }

    private suspend fun withFailure(state: ScanState, failure: FetchResult.Failure, failures: Int, now: Long): ScanState {
        val interval = settings.current().intervalSeconds
        val delay = if (failure.kind == FailureKind.OFFLINE) interval
        else backoff.delaySeconds(interval, failures, failure.kind, failure.retryAfterSeconds)
        return state.copy(
            lastAttemptAt = now,
            failures = failures,
            errorKind = failure.kind,
            errorDetail = failure.detail,
            retryAt = now + TimeUnit.SECONDS.toMillis(delay),
        )
    }

    private suspend fun recordSuccess(before: ScanState, result: FetchResult.Success): ScanOutcome {
        val config = settings.current()
        val offers = result.offers.filter { it.currency == AppSettings.CURRENCY }
        if (offers.isEmpty()) {
            val other = result.offers.map { it.currency }.distinct()
            val detail = if (other.isEmpty()) "Eldorado returned an empty listing page"
            else "Eldorado returned prices in ${other.joinToString()} instead of EUR, so they were not compared"
            return recordFailure(before, FetchResult.Failure(FailureKind.API_CHANGED, detail))
        }
        val now = clock()
        val alertCount = database.withTransaction {
            val stored = dao.allListings().associateBy { it.id }
            val evaluated = DealDetector.evaluate(
                offers, stored.mapValues { (id, l) -> KnownListing(id, l.price, l.alertedPrice) }, config.rules,
            )
            dao.upsertListings(evaluated.map { merge(it, stored[it.offer.id], now) })
            dao.insertPricePoints(
                evaluated.filter { it.change != Change.UNCHANGED }
                    .map { PricePoint(listingId = it.offer.id, price = it.offer.pricePerRobux, at = now) },
            )
            val alerts = evaluated.mapNotNull { toAlert(it, config, now) }
            dao.insertAlerts(alerts)
            evaluated.firstOrNull { it.verdict.passesFilters }?.let { cheapest ->
                dao.insertMarketPoint(MarketPoint(now, cheapest.offer.pricePerRobux, evaluated.size, evaluated.count { it.qualifies }))
            }
            // After a partial read, a missing listing may just be on a page that was not loaded.
            dao.deactivateNotSeenSince(if (result.complete) now else now - PARTIAL_GRACE_MS)
            prune(now)

            val success = before.copy(
                lastAttemptAt = now,
                lastSuccessAt = now,
                listings = evaluated.size,
                complete = result.complete,
                skipped = result.skipped,
                failures = 0,
                errorKind = null,
                errorDetail = null,
                retryAt = 0,
            )
            val pageFailure = result.pageFailure
            dao.saveScanState(if (pageFailure == null) success else withFailure(success, pageFailure, before.failures + 1, now))
            alerts.size
        }
        deliverPending(config)
        return ScanOutcome.Done(offers.size, alertCount)
    }

    private fun merge(item: EvaluatedOffer, old: ListingEntity?, now: Long): ListingEntity {
        val offer = item.offer
        val changed = item.change != Change.UNCHANGED
        return ListingEntity(
            id = offer.id,
            seller = offer.seller,
            price = offer.pricePerRobux,
            discountedPrice = offer.discountedPricePerRobux,
            currency = offer.currency,
            priceUsd = offer.pricePerRobuxUsd,
            available = offer.availableQuantity,
            minQuantity = offer.minQuantity,
            delivery = offer.deliveryTime,
            url = offer.url,
            usdRate = offer.usdRate,
            deliveryMethod = offer.deliveryMethod,
            volumeDiscounts = offer.volumeDiscounts,
            notes = offer.notes,
            sellerVerified = offer.sellerVerified,
            ratingCount = offer.ratingCount,
            ratingPercent = offer.ratingPercent,
            firstSeenAt = old?.firstSeenAt ?: now,
            lastSeenAt = now,
            changedAt = if (changed) now else old?.changedAt ?: now,
            previousPrice = if (changed) item.previousPrice else old?.previousPrice,
            lastChange = if (changed) item.change else old?.lastChange ?: Change.NEW,
            alertedPrice = if (item.alert != null) offer.pricePerRobux else old?.alertedPrice,
            active = true,
        )
    }

    private fun toAlert(item: EvaluatedOffer, config: AppSettings, now: Long): AlertEntity? {
        val kind = item.alert ?: return null
        return AlertEntity(
            listingId = item.offer.id,
            kind = kind,
            price = item.offer.pricePerRobux,
            previousPrice = item.previousPrice,
            target = config.maxPrice,
            seller = item.offer.seller,
            available = item.offer.availableQuantity,
            url = item.offer.url,
            at = now,
            pending = true,
        )
    }

    /** Also picks up alerts saved just before a crash. Old ones are dropped: the deal is probably gone. */
    private suspend fun deliverPending(config: AppSettings) {
        val cutoff = clock() - PENDING_MAX_AGE_MS
        dao.expirePendingAlerts(cutoff)
        val pending = dao.pendingAlerts(cutoff)
        if (pending.isEmpty()) return
        val posted = notifier.postAlerts(pending, config).map { it.key }
        dao.settleAlerts(posted, notified = true)
        dao.settleAlerts(pending.map { it.key } - posted.toSet(), notified = false)
    }

    private suspend fun prune(now: Long) {
        val monthAgo = now - TimeUnit.DAYS.toMillis(KEEP_DAYS)
        dao.pruneListings(monthAgo)
        dao.prunePricePoints(monthAgo)
        dao.pruneMarketPoints(monthAgo)
        dao.pruneAlerts(now - TimeUnit.DAYS.toMillis(KEEP_ALERT_DAYS))
    }

    companion object {
        const val MIN_GAP_MS = 10_000L
        const val BLOCKED_LIMIT = 3
        const val KEEP_DAYS = 30L
        const val KEEP_ALERT_DAYS = 90L
        private const val MAX_WAIT_MS = 24 * 3_600_000L
        private const val PARTIAL_GRACE_MS = 3_600_000L
        private const val PENDING_MAX_AGE_MS = 30 * 60_000L
        private val respectPause = setOf(FailureKind.RATE_LIMITED, FailureKind.BLOCKED, FailureKind.SERVER)
    }
}
