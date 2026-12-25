package com.mayankforge.robuxsniper

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mayankforge.robuxsniper.core.ListingUrls
import com.mayankforge.robuxsniper.ui.FEE_PAGE
import com.mayankforge.robuxsniper.ui.MainViewModel
import com.mayankforge.robuxsniper.ui.SniperRoot
import com.mayankforge.robuxsniper.ui.SniperTheme
import com.mayankforge.robuxsniper.ui.SystemActions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity(), SystemActions {
    private val viewModel: MainViewModel by viewModels {
        viewModelFactory { initializer { MainViewModel((application as RobuxSniperApp).container) } }
    }
    private var requestedListing by mutableStateOf<String?>(null)

    // Scanning starts whatever the answer is: without permission, deals are still saved in the app.
    private val askNotifications = registerForActivityResult(RequestPermission()) {
        viewModel.refreshPhone()
        viewModel.startScanning()
    }

    private val soundPicker = registerForActivityResult(StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val uri = IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            viewModel.update {
                it.copy(soundUri = when (uri) {
                    null -> ""
                    Settings.System.DEFAULT_NOTIFICATION_URI -> null
                    else -> uri.toString()
                })
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Hides the splash as soon as saved data is ready, and never later than SPLASH_LIMIT_MS.
        var ready = false
        splash.setKeepOnScreenCondition { !ready }
        lifecycleScope.launch {
            withTimeoutOrNull(SPLASH_LIMIT_MS) { viewModel.state.first { it.loaded } }
            ready = true
        }
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) requestedListing = intent.getStringExtra(EXTRA_LISTING_ID)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val soundName = remember(state.settings.soundUri) { nameOf(state.settings.soundUri) }
            SniperTheme { SniperRoot(viewModel, this, soundName, requestedListing, { requestedListing = null }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_LISTING_ID)?.let { requestedListing = it }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppVisible()
    }

    override fun startScanning() {
        val container = (application as RobuxSniperApp).container
        val ask = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !container.notifier.canPost()
        if (ask) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.startScanning()
    }

    override fun openUrl(url: String) {
        if (ListingUrls.isTrusted(url) || url == FEE_PAGE) open(Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    override fun pickSound() {
        val current = viewModel.state.value.settings.soundUri
        soundPicker.launchSafely(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(
                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    when (current) {
                        null -> Settings.System.DEFAULT_NOTIFICATION_URI
                        "" -> null
                        else -> current.toUri()
                    },
                ),
        )
    }

    override fun openBatterySettings() = open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    override fun openNotificationSettings() {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName), details)
        } else {
            open(details)
        }
    }

    private fun nameOf(soundUri: String?): String = when (soundUri) {
        null -> "Phone default"
        "" -> "Silent"
        else -> runCatching { RingtoneManager.getRingtone(this, soundUri.toUri())?.getTitle(this) }.getOrNull() ?: "Custom sound"
    }

    private fun open(intent: Intent, fallback: Intent = Intent(Settings.ACTION_SETTINGS)) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            runCatching { startActivity(fallback) }
        }
    }

    private fun androidx.activity.result.ActivityResultLauncher<Intent>.launchSafely(intent: Intent) {
        try {
            launch(intent)
        } catch (_: ActivityNotFoundException) {
            openNotificationSettings()
        }
    }

    companion object {
        const val EXTRA_LISTING_ID = "listing_id"
        private const val SPLASH_LIMIT_MS = 1_500L
    }
}
