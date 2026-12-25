package com.mayankforge.robuxsniper.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.mayankforge.robuxsniper.MainActivity
import com.mayankforge.robuxsniper.R
import com.mayankforge.robuxsniper.core.AlertKind
import com.mayankforge.robuxsniper.core.ListingUrls
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.formatQuantity
import com.mayankforge.robuxsniper.formatUnitPrice
import com.mayankforge.robuxsniper.scan.ScannerService

class Notifier(context: Context) {
    private val app = context.applicationContext
    private val manager = NotificationManagerCompat.from(app)

    fun canPost(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && manager.areNotificationsEnabled()
    }

    /** Posts the cheapest alerts individually and the rest as one summary. Returns the alerts that were posted. */
    fun postAlerts(alerts: List<AlertEntity>, settings: AppSettings): List<AlertEntity> {
        if (!settings.notificationsEnabled || !canPost()) return emptyList()
        val wanted = alerts
            .filter { if (it.kind == AlertKind.NEW_DEAL) settings.newDealAlerts else settings.priceDropAlerts }
            .sortedBy { it.price }
        if (wanted.isEmpty()) return emptyList()
        ensureAlertChannels(settings)
        wanted.take(MAX_INDIVIDUAL).forEach { post(it.listingId, ALERT_ID, alertNotification(it, settings)) }
        if (wanted.size > 1) {
            val cheapest = wanted.first()
            val summary = base(channelId(cheapest.kind, settings), settings)
                .setContentTitle("${wanted.size} Robux deals")
                .setContentText("Cheapest ${formatUnitPrice(cheapest.price)} per Robux")
                .setContentIntent(openApp(null))
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .build()
            post(null, SUMMARY_ID, summary)
        }
        return wanted
    }

    /** Lets the user hear and feel the current alert settings. False when Android blocks notifications. */
    fun postTest(settings: AppSettings): Boolean {
        if (!canPost()) return false
        ensureAlertChannels(settings)
        post(
            null, TEST_ID,
            base(channelId(AlertKind.NEW_DEAL, settings), settings)
                .setContentTitle("Test notification")
                .setContentText("Deal alerts will look and sound like this.")
                .setContentIntent(openApp(null))
                .build(),
        )
        return true
    }

    fun statusNotification(text: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(STATUS_CHANNEL, app.getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW)
            channel.description = app.getString(R.string.channel_status_description)
            channel.setShowBadge(false)
            systemManager()?.createNotificationChannel(channel)
        }
        val stop = PendingIntent.getService(
            app, 1, Intent(app, ScannerService::class.java).setAction(ScannerService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(app, STATUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(app, R.color.signal))
            .setContentTitle("Scanning Robux listings")
            .setContentText(text)
            .setContentIntent(openApp(null))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Stop scanning", stop)
            .build()
    }

    fun updateStatus(text: String) {
        if (canPost()) post(null, STATUS_ID, statusNotification(text))
    }

    /** Tells the user that live scanning ended while they were not looking. */
    fun postScannerNotice(title: String, text: String) {
        if (!canPost()) return
        statusNotification(text) // creates the channel
        post(
            null, NOTICE_ID,
            NotificationCompat.Builder(app, STATUS_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(app, R.color.signal))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp(null))
                .setAutoCancel(true)
                .build(),
        )
    }

    fun cancelScannerNotice() = manager.cancel(NOTICE_ID)

    /**
     * Android freezes a channel's sound and vibration once it exists. Each combination therefore gets its
     * own channel, and channels for combinations no longer in use are removed.
     */
    fun ensureAlertChannels(settings: AppSettings) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = systemManager() ?: return
        val wanted = AlertKind.entries.associateBy { channelId(it, settings) }
        system.notificationChannels
            .filter { (it.id.startsWith(DEALS_PREFIX) || it.id.startsWith(DROPS_PREFIX)) && it.id !in wanted }
            .forEach { system.deleteNotificationChannel(it.id) }
        wanted.forEach { (id, kind) ->
            val name = app.getString(if (kind == AlertKind.NEW_DEAL) R.string.channel_deals else R.string.channel_drops)
            val channel = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(
                soundUri(settings),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            channel.enableVibration(settings.vibrate)
            if (settings.vibrate) channel.vibrationPattern = VIBRATION
            system.createNotificationChannel(channel)
        }
    }

    fun channelId(kind: AlertKind, settings: AppSettings): String {
        val prefix = if (kind == AlertKind.NEW_DEAL) DEALS_PREFIX else DROPS_PREFIX
        val variant = "${settings.soundUri ?: "default"}|${settings.vibrate}".hashCode().toUInt().toString(16)
        return prefix + variant
    }

    private fun alertNotification(alert: AlertEntity, settings: AppSettings): Notification {
        val price = formatUnitPrice(alert.price)
        val title = when (alert.kind) {
            AlertKind.NEW_DEAL -> "New deal: $price per Robux"
            AlertKind.PRICE_DROP -> "Price drop: $price per Robux"
        }
        val details = buildList {
            alert.previousPrice?.takeIf { alert.kind == AlertKind.PRICE_DROP }?.let { add("Was ${formatUnitPrice(it)}") }
            alert.available?.let { add("${formatQuantity(it)} in stock") }
            alert.seller?.let { add("Seller $it") }
        }.joinToString(", ").ifEmpty { "Tap to see the listing" }
        val builder = base(channelId(alert.kind, settings), settings)
            .setContentTitle(title)
            .setContentText(details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setContentIntent(openApp(alert.listingId))
            .setWhen(alert.at)
            .setShowWhen(true)
            .setGroup(GROUP)
        alert.url?.takeIf(ListingUrls::isTrusted)?.let { url ->
            val view = PendingIntent.getActivity(
                app, url.hashCode(), Intent(Intent.ACTION_VIEW, url.toUri()),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, "Open on Eldorado", view)
        }
        return builder.build()
    }

    private fun base(channel: String, settings: AppSettings): NotificationCompat.Builder {
        val builder = NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(app, R.color.signal))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setSound(soundUri(settings))
            builder.setVibrate(if (settings.vibrate) VIBRATION else longArrayOf(0))
        }
        return builder
    }

    private fun soundUri(settings: AppSettings): Uri? = when (val sound = settings.soundUri) {
        null -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        "" -> null
        else -> sound.toUri()
    }

    private fun openApp(listingId: String?): PendingIntent {
        val intent = Intent(app, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (listingId != null) intent.putExtra(MainActivity.EXTRA_LISTING_ID, listingId)
        return PendingIntent.getActivity(
            app, listingId?.hashCode() ?: 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun post(tag: String?, id: Int, notification: Notification) {
        try {
            manager.notify(tag, id, notification)
        } catch (_: SecurityException) {
            // Permission was withdrawn between the check and the call. The alert stays in the history.
        }
    }

    private fun systemManager() = app.getSystemService<NotificationManager>()

    companion object {
        const val STATUS_ID = 1
        const val ALERT_ID = 2
        const val SUMMARY_ID = 3
        const val TEST_ID = 4
        const val NOTICE_ID = 5
        const val MAX_INDIVIDUAL = 5
        const val STATUS_CHANNEL = "scanner_status"
        private const val DEALS_PREFIX = "deals_"
        private const val DROPS_PREFIX = "drops_"
        private const val GROUP = "deals"
        private val VIBRATION = longArrayOf(0, 180, 120, 180)
    }
}
