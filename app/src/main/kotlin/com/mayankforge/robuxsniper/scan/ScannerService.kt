package com.mayankforge.robuxsniper.scan

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.mayankforge.robuxsniper.AppContainer
import com.mayankforge.robuxsniper.RobuxSniperApp
import com.mayankforge.robuxsniper.core.DealDetector
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.formatDuration
import com.mayankforge.robuxsniper.formatUnitPrice
import com.mayankforge.robuxsniper.notify.Notifier
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Scans at the chosen interval while its notification is visible. */
class ScannerService : LifecycleService() {
    private lateinit var container: AppContainer
    private var loop: Job? = null
    private var stopWatch: Job? = null
    private val wakeLock by lazy {
        getSystemService<PowerManager>()?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RobuxSniper:scan")
            ?.apply { setReferenceCounted(false) }
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as RobuxSniperApp).container
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!enterForeground()) {
            container.controller.onServicePaused(PauseReason.NOT_ALLOWED)
            stopSelf()
            return START_NOT_STICKY
        }
        if (stopWatch == null) {
            stopWatch = lifecycleScope.launch {
                container.settings.settings.first { !it.scanningEnabled }
                stopSelf()
            }
        }
        if (intent?.action == ACTION_STOP) {
            container.scope.launch { container.controller.stop() }
            return START_NOT_STICKY
        }
        if (loop?.isActive != true) {
            container.controller.onServiceStarted()
            loop = lifecycleScope.launch { scanUntilStopped() }
        }
        return START_STICKY
    }

    private fun enterForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this, Notifier.STATUS_ID, container.notifier.statusNotification("Starting"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        true
    } catch (_: IllegalStateException) {
        false
    }

    private suspend fun scanUntilStopped() {
        while (true) {
            val config = container.settings.current()
            if (!config.scanningEnabled) return
            hold(SCAN_LIMIT_MS)
            val outcome = container.engine.scan()
            if (container.controller.stopIfBlocked()) return
            val wait = container.engine.nextAutomaticDelay()
            container.notifier.updateStatus(describe(outcome, wait))
            // Bounded lock: without it the phone sleeps through the wait when its screen is off.
            if (config.keepAwake) hold(wait + SCAN_LIMIT_MS) else release()
            withTimeoutOrNull(wait) { reasonToScanEarly(outcome).first() }
        }
    }

    private fun reasonToScanEarly(outcome: ScanOutcome): Flow<Any> {
        val intervalChanged = container.settings.settings.map { it.intervalSeconds }.distinctUntilChanged().drop(1)
        val offline = (outcome as? ScanOutcome.Failed)?.kind == FailureKind.OFFLINE
        val backOnline = if (offline) container.device.online.filter { it } else emptyFlow()
        return merge(intervalChanged, backOnline)
    }

    private suspend fun describe(outcome: ScanOutcome, wait: Long): String {
        val next = "next check in ${formatDuration(TimeUnit.MILLISECONDS.toSeconds(wait))}"
        return when (outcome) {
            is ScanOutcome.Failed -> "${outcome.detail}, $next"
            is ScanOutcome.TooSoon -> "Waiting, $next"
            is ScanOutcome.Done -> {
                val rules = container.settings.current().rules
                val cheapest = container.database.dao().activeListings().first()
                    .filter { DealDetector.verdict(it.toOffer(), rules).passesFilters }.minByOrNull { it.price }
                if (cheapest == null) "No listing passes your filters, $next"
                else "Cheapest ${formatUnitPrice(cheapest.price)} of ${outcome.listings} listings, $next"
            }
        }
    }

    private fun hold(millis: Long) {
        wakeLock?.acquire(millis)
    }

    private fun release() {
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    /** Android 15 and later end this kind of service after 6 hours in the background per day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        container.controller.onServicePaused(PauseReason.TIME_LIMIT)
        stopSelf()
    }

    override fun onDestroy() {
        loop?.cancel()
        release()
        container.controller.onServiceStopped()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.mayankforge.robuxsniper.STOP"
        private const val SCAN_LIMIT_MS = 180_000L
    }
}
