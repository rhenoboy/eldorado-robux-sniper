package com.mayankforge.robuxsniper.system

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PowerManager
import androidx.core.content.getSystemService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** Android restrictions that can delay or stop background scanning. */
data class BackgroundLimits(
    val batteryOptimized: Boolean = false,
    val backgroundRestricted: Boolean = false,
    val batterySaver: Boolean = false,
)

class DeviceStatus(context: Context) {
    private val app = context.applicationContext
    private val connectivity = app.getSystemService<ConnectivityManager>()

    fun isOnline(): Boolean {
        val manager = connectivity ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    val online: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(true) }
            override fun onLost(network: Network) { trySend(isOnline()) }
        }
        trySend(isOnline())
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        connectivity?.registerNetworkCallback(request, callback)
        awaitClose { connectivity?.unregisterNetworkCallback(callback) }
    }.conflate().distinctUntilChanged()

    fun backgroundLimits(): BackgroundLimits {
        val power = app.getSystemService<PowerManager>()
        return BackgroundLimits(
            batteryOptimized = power?.isIgnoringBatteryOptimizations(app.packageName) == false,
            backgroundRestricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                app.getSystemService<ActivityManager>()?.isBackgroundRestricted == true,
            batterySaver = power?.isPowerSaveMode == true,
        )
    }
}
