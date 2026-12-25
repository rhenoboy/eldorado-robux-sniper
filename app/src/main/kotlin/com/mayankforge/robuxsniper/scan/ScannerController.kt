package com.mayankforge.robuxsniper.scan

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mayankforge.robuxsniper.RobuxSniperApp
import com.mayankforge.robuxsniper.data.SettingsStore
import com.mayankforge.robuxsniper.notify.Notifier
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why live scanning is not running although the user switched the scanner on. */
enum class PauseReason { TIME_LIMIT, NOT_ALLOWED }

/**
 * Starts and stops scanning.
 *
 * Live scanning runs in a foreground service at the chosen interval. A 15-minute WorkManager job stays
 * scheduled next to it, so checks go on at a slower pace whenever Android does not allow the service.
 */
class ScannerController(
    context: Context,
    private val settings: SettingsStore,
    private val engine: ScanEngine,
    private val notifier: Notifier,
) {
    private val app = context.applicationContext
    private val _live = MutableStateFlow(false)
    private val _paused = MutableStateFlow<PauseReason?>(null)
    val live: StateFlow<Boolean> = _live.asStateFlow()
    val paused: StateFlow<PauseReason?> = _paused.asStateFlow()

    /** Call only while the app is on screen: Android refuses foreground services started from the background. */
    suspend fun start() {
        engine.resetFailures()
        settings.update { it.copy(scanningEnabled = true) }
        scheduleBackgroundChecks()
        startService()
    }

    suspend fun stop() {
        // The service watches this setting and stops itself. Stopping it from here could hit it before it has
        // shown its notification, which Android treats as a crash.
        settings.update { it.copy(scanningEnabled = false) }
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        notifier.cancelScannerNotice()
        _paused.value = null
    }

    /** Returns to live scanning when the app is opened after a restart or an Android pause. */
    suspend fun resumeIfNeeded() {
        if (!settings.current().scanningEnabled || _live.value) return
        notifier.cancelScannerNotice()
        scheduleBackgroundChecks()
        startService()
    }

    /** Stops for good when Eldorado refuses access several times in a row. True if it did. */
    suspend fun stopIfBlocked(): Boolean {
        if (!engine.isPersistentlyBlocked()) return false
        stop()
        notifier.postScannerNotice("Scanner stopped", "Eldorado refused ${ScanEngine.BLOCKED_LIMIT} checks in a row. Open the app to try again.")
        return true
    }

    fun onServiceStarted() {
        _live.value = true
        _paused.value = null
    }

    fun onServiceStopped() {
        _live.value = false
    }

    fun onServicePaused(reason: PauseReason) {
        _paused.value = reason
        if (reason == PauseReason.TIME_LIMIT) {
            notifier.postScannerNotice(
                "Live scanning paused by Android",
                "Android limits background scanning to 6 hours a day. Checks continue about every 15 minutes. Open the app to go live again.",
            )
        }
    }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(app, Intent(app, ScannerService::class.java))
        } catch (_: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: the 15-minute checks keep running.
            onServicePaused(PauseReason.NOT_ALLOWED)
        }
    }

    private fun scheduleBackgroundChecks() {
        val request = PeriodicWorkRequestBuilder<ScanWorker>(BACKGROUND_MINUTES, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(BACKGROUND_MINUTES, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    companion object {
        const val WORK_NAME = "background-scan"
        const val BACKGROUND_MINUTES = 15L
    }
}

class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as RobuxSniperApp).container
        val enabled = container.settings.current().scanningEnabled
        if (enabled && !container.controller.live.value) {
            container.engine.scan()
            container.controller.stopIfBlocked()
        }
        // A failed scan is saved with its own back-off, so WorkManager must not retry on top of it.
        return Result.success()
    }
}
