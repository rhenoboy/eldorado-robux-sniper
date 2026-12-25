package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.core.PaymentFee
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.formatDuration
import com.mayankforge.robuxsniper.parseDecimal
import com.mayankforge.robuxsniper.parseQuantity

val intervalChoices = listOf(60L, 120L, 300L, 600L, 900L, 1_800L)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: UiState,
    soundName: String,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onPickSound: () -> Unit,
    onTestNotification: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenFeePage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = state.settings
    if (!state.loaded) return
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        ScreenTitle("Settings")

        SectionTitle("Deal target")
        NumberSetting(
            "Maximum price per Robux, in euro", s.maxPrice.toPlainString(), "For example 0.00250", KeyboardType.Decimal,
            valid = { t -> parseDecimal(t)?.let { it.signum() > 0 } == true }, error = "Enter a price above 0, such as 0.00250",
        ) { t -> onChange { it.copy(maxPrice = parseDecimal(t) ?: it.maxPrice) } }
        NumberSetting(
            "Minimum Robux in stock", s.minQuantity.toString(), "0 shows every listing", KeyboardType.Number,
            valid = { parseQuantity(it) != null }, error = "Enter a whole number, or 0 for no minimum",
        ) { t -> onChange { it.copy(minQuantity = parseQuantity(t) ?: it.minQuantity) } }
        SwitchSetting(
            "Accept login listings", "Sellers of these ask for your Roblox password. Sharing it can cost you your account.", s.allowLoginListings,
        ) { v -> onChange { it.copy(allowLoginListings = v) } }

        SectionTitle("Payment fee")
        Text(
            "Eldorado adds a fee at checkout, published as 8% + $0.30. Nothing is added when you pay with your Eldorado balance.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onOpenFeePage, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Read Eldorado's fee page") }
        SwitchSetting("I pay with Eldorado balance", "Leaves the fee out of every estimate", s.payWithBalance) { v -> onChange { it.copy(payWithBalance = v) } }
        if (!s.payWithBalance) {
            NumberSetting(
                "Fee percentage", s.feePercent.toPlainString(), "Published: ${PaymentFee.PUBLISHED.percent.toPlainString()}", KeyboardType.Decimal,
                valid = { t -> parseDecimal(t)?.let { it.toDouble() <= 100 } == true }, error = "Enter a percentage from 0 to 100",
            ) { t -> onChange { it.copy(feePercent = parseDecimal(t) ?: it.feePercent) } }
            NumberSetting(
                "Fixed fee, in US dollars", s.feeFixedUsd.toPlainString(), "Published: ${PaymentFee.PUBLISHED.fixedUsd.toPlainString()}", KeyboardType.Decimal,
                valid = { parseDecimal(it) != null }, error = "Enter an amount such as 0.30",
            ) { t -> onChange { it.copy(feeFixedUsd = parseDecimal(t) ?: it.feeFixedUsd) } }
        }
        NumberSetting(
            "Robux you usually buy", s.orderQuantity.toString(), "Used to spread the fixed fee over your order", KeyboardType.Number,
            valid = { t -> (parseQuantity(t) ?: 0) > 0 }, error = "Enter a whole number above 0",
        ) { t -> onChange { it.copy(orderQuantity = parseQuantity(t) ?: it.orderQuantity) } }
        SwitchSetting(
            "Include the fee in the target", "Only listings at or below your target with the fee added count as deals", s.includeFee,
        ) { v -> onChange { it.copy(includeFee = v) } }

        SectionTitle("Scanning")
        Text("Check every", style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            intervalChoices.forEach { seconds ->
                FilterChip(s.intervalSeconds == seconds, { onChange { it.copy(intervalSeconds = seconds) } }, { Text(formatDuration(seconds)) })
            }
        }
        Text(
            "Applies to live scanning. After an error or a rate limit the app waits longer by itself.",
            Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SwitchSetting("Keep checking with the screen off", "Keeps the processor awake while scanning, which uses more battery", s.keepAwake) { v ->
            onChange { it.copy(keepAwake = v) }
        }

        SectionTitle("Notifications")
        SwitchSetting("Notifications", "Alerts are saved in the history either way", s.notificationsEnabled) { v -> onChange { it.copy(notificationsEnabled = v) } }
        SwitchSetting("New deals", null, s.newDealAlerts, s.notificationsEnabled) { v -> onChange { it.copy(newDealAlerts = v) } }
        SwitchSetting("Price drops", null, s.priceDropAlerts, s.notificationsEnabled) { v -> onChange { it.copy(priceDropAlerts = v) } }
        SwitchSetting("Vibrate", null, s.vibrate, s.notificationsEnabled) { v -> onChange { it.copy(vibrate = v) } }
        LedgerRow("Sound", soundName, onClick = onPickSound, actionLabel = "Change")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onTestNotification) { Text("Send a test") }
            TextButton(onOpenNotificationSettings) { Text("System settings") }
        }

        SectionTitle("Background scanning")
        Text(
            "Live scanning runs with a visible notification. From Android 15, Android stops it after 6 hours a day in the background. " +
                "Checks then continue about every 15 minutes until you open the app. After a phone restart, open the app once to go live again.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LedgerRow(
            "Battery optimisation", if (state.limits.batteryOptimized) "On, may delay checks" else "Off",
            onClick = onOpenBatterySettings, actionLabel = "Change",
        )
        Text(
            "No account is needed. This app never asks for an Eldorado or Roblox password and never places orders.",
            Modifier.padding(vertical = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchSetting(title: String, detail: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f)
            Text(title, style = MaterialTheme.typography.titleSmall, color = color)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** A number that is saved with its own button, so a half-typed target never reaches the scanner. */
@Composable
private fun NumberSetting(
    label: String,
    saved: String,
    hint: String,
    keyboard: KeyboardType,
    valid: (String) -> Boolean,
    error: String,
    onSave: (String) -> Unit,
) {
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    val focus = LocalFocusManager.current
    val ok = valid(text)
    val changed = text != saved
    val save = {
        if (ok && changed) onSave(text)
        if (ok) focus.clearFocus()
    }
    OutlinedTextField(
        text, { text = it.take(16) }, Modifier.fillMaxWidth().padding(vertical = 6.dp), singleLine = true, textStyle = figures(17),
        label = { Text(label) }, isError = !ok,
        supportingText = { Text(if (!ok) error else if (changed) "Not saved yet" else hint) },
        trailingIcon = if (changed) ({ TextButton({ save() }, enabled = ok) { Text("Save") } }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { save() }),
    )
}
