package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AutoSmsApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoSmsApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sharedPrefs = remember {
        context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
    }

    var isEnabled by remember {
        mutableStateOf(sharedPrefs.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false))
    }
    var smsMessage by remember {
        mutableStateOf(
            sharedPrefs.getString(AutoReplyStore.KEY_SMS_MESSAGE, AutoReplyStore.DEFAULT_MESSAGE)
                ?: AutoReplyStore.DEFAULT_MESSAGE
        )
    }

    var activeSubscriptions by remember { mutableStateOf<List<SubscriptionInfo>>(emptyList()) }
    var selectedSubscriptionId by remember {
        mutableIntStateOf(sharedPrefs.getInt(AutoReplyStore.KEY_SIM_SUB_ID, -1))
    }

    var blocklist by remember {
        mutableStateOf(sharedPrefs.getStringSet(AutoReplyStore.KEY_BLOCKLIST, emptySet())?.toSet() ?: emptySet())
    }
    var newBlockNumber by remember { mutableStateOf("") }

    var missingPermissions by remember { mutableStateOf(AutoReplyStore.missingCorePermissions(context)) }
    var hasNotifications by remember { mutableStateOf(AutoReplyStore.hasNotificationPermission(context)) }
    var activityLogs by remember { mutableStateOf(AutoReplyStore.readLogs(context)) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    fun refreshState() {
        missingPermissions = AutoReplyStore.missingCorePermissions(context)
        hasNotifications = AutoReplyStore.hasNotificationPermission(context)
        activityLogs = AutoReplyStore.readLogs(context)

        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            val subscriptionManager =
                context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            try {
                val subs = subscriptionManager?.activeSubscriptionInfoList ?: emptyList()
                activeSubscriptions = subs
                if (subs.isNotEmpty() && selectedSubscriptionId != -1 && subs.none { it.subscriptionId == selectedSubscriptionId }) {
                    selectedSubscriptionId = -1
                    sharedPrefs.edit().putInt(AutoReplyStore.KEY_SIM_SUB_ID, -1).apply()
                }
            } catch (_: SecurityException) {
                activeSubscriptions = emptyList()
            }
        } else {
            activeSubscriptions = emptyList()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshState()
        val coreGranted = AutoReplyStore.hasCorePermissions(context)
        if (coreGranted) {
            isEnabled = true
            sharedPrefs.edit().putBoolean(AutoReplyStore.KEY_IS_ENABLED, true).apply()
            statusBanner = if (!AutoReplyStore.hasNotificationPermission(context)) {
                "Auto-reply is active, but notifications are disabled."
            } else {
                null
            }
        } else {
            isEnabled = false
            sharedPrefs.edit().putBoolean(AutoReplyStore.KEY_IS_ENABLED, false).apply()
            val names = AutoReplyStore.missingCorePermissions(context).joinToString(", ") {
                permissionLabel(it)
            }
            statusBanner = "Missing required permission(s): $names"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Auto SMS Reply") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (isEnabled && missingPermissions.isEmpty()) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Reply Status",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = when {
                                isEnabled && missingPermissions.isEmpty() -> "Active: Listening for missed calls"
                                isEnabled && missingPermissions.isNotEmpty() -> "Action needed: Required permissions missing"
                                else -> "Inactive: Auto-reply is disabled"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        modifier = Modifier.testTag("auto_reply_switch"),
                        onCheckedChange = { checked ->
                            if (checked) {
                                val permissionsToRequest = AutoReplyStore.corePermissions.toMutableList()
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                permissionLauncher.launch(permissionsToRequest.toTypedArray())
                            } else {
                                isEnabled = false
                                sharedPrefs.edit().putBoolean(AutoReplyStore.KEY_IS_ENABLED, false).apply()
                                statusBanner = null
                            }
                        }
                    )
                }
            }

            if (missingPermissions.isNotEmpty() || statusBanner != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val message = statusBanner ?: run {
                            val names = missingPermissions.joinToString(", ") { permissionLabel(it) }
                            "Missing required permission(s): $names"
                        }
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        if (missingPermissions.isNotEmpty()) {
                            Text(
                                text = "Tip: If you installed this APK manually on Android 13+, open App Info → menu (⋮) → Allow restricted settings, then grant SMS and Call Log permissions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Button(
                                onClick = { openAppSettings(context) },
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Text("Open App Settings")
                            }
                        }
                    }
                }
            }

            if (isEnabled && !hasNotifications && missingPermissions.isEmpty()) {
                Text(
                    text = "Notifications are off — SMS replies will still send, but delivery alerts won't appear.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isEnabled && activeSubscriptions.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }

                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded }
                ) {
                    val selectedSubName = if (selectedSubscriptionId == -1) {
                        "Default SIM"
                    } else {
                        activeSubscriptions.find { it.subscriptionId == selectedSubscriptionId }?.let { subInfo ->
                            val displayName = subInfo.displayName?.toString() ?: "SIM"
                            val carrierName = subInfo.carrierName?.toString() ?: "Unknown"
                            "$displayName ($carrierName)"
                        } ?: "Default SIM"
                    }

                    OutlinedTextField(
                        value = selectedSubName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Send SMS From") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                            .testTag("sim_selector_field")
                    )

                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Default SIM") },
                            onClick = {
                                selectedSubscriptionId = -1
                                sharedPrefs.edit().putInt(AutoReplyStore.KEY_SIM_SUB_ID, -1).apply()
                                expanded = false
                            }
                        )
                        activeSubscriptions.forEach { subInfo ->
                            DropdownMenuItem(
                                text = {
                                    val displayName = subInfo.displayName?.toString() ?: "SIM"
                                    val carrierName = subInfo.carrierName?.toString() ?: "Unknown"
                                    Text("$displayName ($carrierName)")
                                },
                                onClick = {
                                    selectedSubscriptionId = subInfo.subscriptionId
                                    sharedPrefs.edit().putInt(AutoReplyStore.KEY_SIM_SUB_ID, subInfo.subscriptionId).apply()
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = smsMessage,
                onValueChange = {
                    smsMessage = it
                    sharedPrefs.edit().putString(AutoReplyStore.KEY_SMS_MESSAGE, it).apply()
                },
                label = { Text("Reply Message") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reply_message_input"),
                minLines = 3,
                maxLines = 5,
                textStyle = MaterialTheme.typography.bodyLarge
            )

            Text(
                text = "When active, this app replies once per 24 hours to each missed or declined call. Standard SMS rates apply.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Text(
                text = "Excluded Numbers (Blocklist)",
                style = MaterialTheme.typography.titleMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newBlockNumber,
                    onValueChange = { newBlockNumber = it },
                    label = { Text("Phone Number") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("blocklist_number_input"),
                    singleLine = true
                )
                Button(
                    modifier = Modifier.testTag("add_block_button"),
                    onClick = {
                        if (newBlockNumber.isNotBlank()) {
                            val updatedList = blocklist + newBlockNumber.trim()
                            blocklist = updatedList
                            sharedPrefs.edit().putStringSet(AutoReplyStore.KEY_BLOCKLIST, updatedList).apply()
                            newBlockNumber = ""
                        }
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add number")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }

            if (blocklist.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        blocklist.forEach { number ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = number,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                IconButton(
                                    modifier = Modifier.testTag("remove_block_button"),
                                    onClick = {
                                        val updatedList = blocklist - number
                                        blocklist = updatedList
                                        sharedPrefs.edit().putStringSet(AutoReplyStore.KEY_BLOCKLIST, updatedList).apply()
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove $number")
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Recent Activity",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        modifier = Modifier.testTag("refresh_logs_button"),
                        onClick = { refreshState() }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh activity")
                    }
                    if (activityLogs.isNotEmpty()) {
                        TextButton(
                            modifier = Modifier.testTag("clear_logs_button"),
                            onClick = {
                                AutoReplyStore.clearLogs(context)
                                activityLogs = emptyList()
                            }
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            OutlinedButton(
                modifier = Modifier.testTag("reset_cooldowns_button"),
                onClick = {
                    AutoReplyStore.clearCooldowns(context)
                    AutoReplyStore.appendLog(context, "24-hour cooldowns cleared for testing")
                    activityLogs = AutoReplyStore.readLogs(context)
                }
            ) {
                Text("Reset 24h Cooldowns")
            }

            if (activityLogs.isEmpty()) {
                Text(
                    text = "No call activity recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        activityLogs.forEach { entry ->
                            Column {
                                Text(
                                    text = entry.formattedTime(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (entry.isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun permissionLabel(permission: String): String {
    return when (permission) {
        Manifest.permission.READ_PHONE_STATE -> "Phone"
        Manifest.permission.READ_CALL_LOG -> "Call Log"
        Manifest.permission.SEND_SMS -> "SMS"
        Manifest.permission.POST_NOTIFICATIONS -> "Notifications"
        else -> permission
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}
