package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
    val sharedPrefs = context.getSharedPreferences("auto_reply_prefs", Context.MODE_PRIVATE)

    var isEnabled by remember { mutableStateOf(sharedPrefs.getBoolean("is_enabled", false)) }
    var smsMessage by remember {
        mutableStateOf(sharedPrefs.getString("sms_message", "I missed your call. I'll call you back later.") ?: "")
    }

    var activeSubscriptions by remember { mutableStateOf<List<SubscriptionInfo>>(emptyList()) }
    var selectedSubscriptionId by remember { mutableStateOf(sharedPrefs.getInt("sim_subscription_id", -1)) }

    var blocklist by remember { mutableStateOf(sharedPrefs.getStringSet("blocklist", emptySet())?.toSet() ?: emptySet()) }
    var newBlockNumber by remember { mutableStateOf("") }

    fun refreshSubscriptions() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            try {
                val subs = subscriptionManager?.activeSubscriptionInfoList ?: emptyList()
                activeSubscriptions = subs
                if (subs.isNotEmpty() && subs.none { it.subscriptionId == selectedSubscriptionId }) {
                    selectedSubscriptionId = -1
                }
            } catch (e: SecurityException) {
                // Ignore
            }
        }
    }

    LaunchedEffect(isEnabled) {
        if (isEnabled) {
            refreshSubscriptions()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            isEnabled = true
            sharedPrefs.edit().putBoolean("is_enabled", true).apply()
            refreshSubscriptions()
        } else {
            isEnabled = false
            sharedPrefs.edit().putBoolean("is_enabled", false).apply()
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
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (isEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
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
                            text = if (isEnabled) "Active: Listening for missed calls" else "Inactive: Auto-reply is disabled",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                val permissionsToRequest = mutableListOf(
                                    Manifest.permission.READ_PHONE_STATE,
                                    Manifest.permission.READ_CALL_LOG,
                                    Manifest.permission.SEND_SMS
                                )
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                    permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                permissionLauncher.launch(permissionsToRequest.toTypedArray())
                            } else {
                                isEnabled = false
                                sharedPrefs.edit().putBoolean("is_enabled", false).apply()
                            }
                        }
                    )
                }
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
                    )

                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Default SIM") },
                            onClick = {
                                selectedSubscriptionId = -1
                                sharedPrefs.edit().putInt("sim_subscription_id", -1).apply()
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
                                    sharedPrefs.edit().putInt("sim_subscription_id", subInfo.subscriptionId).apply()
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
                    sharedPrefs.edit().putString("sms_message", it).apply()
                },
                label = { Text("Reply Message") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 5,
                textStyle = MaterialTheme.typography.bodyLarge
            )

            Text(
                text = "Note: When active, this app will automatically send the above SMS message to any missed call. Standard SMS rates may apply depending on your carrier.",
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
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Button(
                    onClick = {
                        if (newBlockNumber.isNotBlank()) {
                            val updatedList = blocklist + newBlockNumber.trim()
                            blocklist = updatedList
                            sharedPrefs.edit().putStringSet("blocklist", updatedList).apply()
                            newBlockNumber = ""
                        }
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add")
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
                                    onClick = {
                                        val updatedList = blocklist - number
                                        blocklist = updatedList
                                        sharedPrefs.edit().putStringSet("blocklist", updatedList).apply()
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
