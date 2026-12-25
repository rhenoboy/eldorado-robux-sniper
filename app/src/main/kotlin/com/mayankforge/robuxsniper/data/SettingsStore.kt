package com.mayankforge.robuxsniper.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mayankforge.robuxsniper.core.DealRules
import com.mayankforge.robuxsniper.core.PaymentFee
import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    val scanningEnabled: Boolean = false,
    /** The user has read the notice about Eldorado's terms. */
    val termsAccepted: Boolean = false,
    val maxPrice: BigDecimal = DEFAULT_MAX_PRICE,
    val intervalSeconds: Long = 120,
    val minQuantity: Long = 0,
    val allowLoginListings: Boolean = false,
    val includeFee: Boolean = false,
    val payWithBalance: Boolean = false,
    val feePercent: BigDecimal = PaymentFee.PUBLISHED.percent,
    val feeFixedUsd: BigDecimal = PaymentFee.PUBLISHED.fixedUsd,
    val orderQuantity: Long = 1_000,
    val keepAwake: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val newDealAlerts: Boolean = true,
    val priceDropAlerts: Boolean = true,
    /** Null uses the phone's default notification sound, an empty string is silent. */
    val soundUri: String? = null,
    val vibrate: Boolean = true,
) {
    val fee get() = if (payWithBalance) PaymentFee.NONE else PaymentFee(feePercent, feeFixedUsd)
    val rules get() = DealRules(
        maxPrice = maxPrice,
        currency = CURRENCY,
        minQuantity = minQuantity,
        includeFee = includeFee,
        fee = fee,
        orderQuantity = orderQuantity,
        allowLogin = allowLoginListings,
    )

    companion object {
        const val CURRENCY = "EUR"
        val DEFAULT_MAX_PRICE = BigDecimal("0.00250")
        const val MIN_INTERVAL_SECONDS = 60L
        const val MAX_INTERVAL_SECONDS = 3_600L
    }
}

private val Context.settingsFile by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SettingsStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsFile)

    val settings: Flow<AppSettings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)
        .distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(change: (AppSettings) -> AppSettings) {
        store.edit { prefs -> write(prefs, sanitize(change(read(prefs)))) }
    }

    private fun sanitize(s: AppSettings) = s.copy(
        maxPrice = s.maxPrice.takeIf { it.signum() > 0 } ?: AppSettings.DEFAULT_MAX_PRICE,
        intervalSeconds = s.intervalSeconds.coerceIn(AppSettings.MIN_INTERVAL_SECONDS, AppSettings.MAX_INTERVAL_SECONDS),
        minQuantity = s.minQuantity.coerceAtLeast(0),
        orderQuantity = s.orderQuantity.coerceAtLeast(1),
        feePercent = s.feePercent.max(BigDecimal.ZERO),
        feeFixedUsd = s.feeFixedUsd.max(BigDecimal.ZERO),
    )

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return sanitize(
            AppSettings(
                scanningEnabled = p[SCANNING] ?: d.scanningEnabled,
                maxPrice = p[MAX_PRICE]?.toBigDecimalOrNull() ?: d.maxPrice,
                intervalSeconds = p[INTERVAL] ?: d.intervalSeconds,
                minQuantity = p[MIN_QUANTITY] ?: d.minQuantity,
                termsAccepted = p[TERMS] ?: d.termsAccepted,
                allowLoginListings = p[LOGIN_LISTINGS] ?: d.allowLoginListings,
                includeFee = p[INCLUDE_FEE] ?: d.includeFee,
                payWithBalance = p[BALANCE] ?: d.payWithBalance,
                feePercent = p[FEE_PERCENT]?.toBigDecimalOrNull() ?: d.feePercent,
                feeFixedUsd = p[FEE_FIXED]?.toBigDecimalOrNull() ?: d.feeFixedUsd,
                orderQuantity = p[ORDER_QUANTITY] ?: d.orderQuantity,
                keepAwake = p[KEEP_AWAKE] ?: d.keepAwake,
                notificationsEnabled = p[NOTIFICATIONS] ?: d.notificationsEnabled,
                newDealAlerts = p[NEW_DEALS] ?: d.newDealAlerts,
                priceDropAlerts = p[PRICE_DROPS] ?: d.priceDropAlerts,
                soundUri = p[SOUND],
                vibrate = p[VIBRATE] ?: d.vibrate,
            ),
        )
    }

    private fun write(p: androidx.datastore.preferences.core.MutablePreferences, s: AppSettings) {
        p[SCANNING] = s.scanningEnabled
        p[MAX_PRICE] = s.maxPrice.toPlainString()
        p[INTERVAL] = s.intervalSeconds
        p[MIN_QUANTITY] = s.minQuantity
        p[TERMS] = s.termsAccepted
        p[LOGIN_LISTINGS] = s.allowLoginListings
        p[INCLUDE_FEE] = s.includeFee
        p[BALANCE] = s.payWithBalance
        p[FEE_PERCENT] = s.feePercent.toPlainString()
        p[FEE_FIXED] = s.feeFixedUsd.toPlainString()
        p[ORDER_QUANTITY] = s.orderQuantity
        p[KEEP_AWAKE] = s.keepAwake
        p[NOTIFICATIONS] = s.notificationsEnabled
        p[NEW_DEALS] = s.newDealAlerts
        p[PRICE_DROPS] = s.priceDropAlerts
        s.soundUri.let { if (it == null) p.remove(SOUND) else p[SOUND] = it }
        p[VIBRATE] = s.vibrate
    }

    private companion object {
        val SCANNING = booleanPreferencesKey("scanning")
        val MAX_PRICE = stringPreferencesKey("max_price")
        val INTERVAL = longPreferencesKey("interval_seconds")
        val MIN_QUANTITY = longPreferencesKey("min_quantity")
        val TERMS = booleanPreferencesKey("terms_accepted")
        val LOGIN_LISTINGS = booleanPreferencesKey("allow_login_listings")
        val INCLUDE_FEE = booleanPreferencesKey("include_fee")
        val BALANCE = booleanPreferencesKey("pay_with_balance")
        val FEE_PERCENT = stringPreferencesKey("fee_percent")
        val FEE_FIXED = stringPreferencesKey("fee_fixed_usd")
        val ORDER_QUANTITY = longPreferencesKey("order_quantity")
        val KEEP_AWAKE = booleanPreferencesKey("keep_awake")
        val NOTIFICATIONS = booleanPreferencesKey("notifications")
        val NEW_DEALS = booleanPreferencesKey("new_deal_alerts")
        val PRICE_DROPS = booleanPreferencesKey("price_drop_alerts")
        val SOUND = stringPreferencesKey("sound_uri")
        val VIBRATE = booleanPreferencesKey("vibrate")
    }
}
