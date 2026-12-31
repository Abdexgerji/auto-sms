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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.RecentCallersBottomSheet
import com.example.ui.components.SimPickerBottomSheet
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.BlocklistScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

private enum class AppDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Home", Icons.Rounded.Sms, Icons.Outlined.Sms, "nav_home"),
    BLOCKLIST("Excluded", Icons.Rounded.Block, Icons.Outlined.Block, "nav_blocklist"),
    ACTIVITY("Activity", Icons.Rounded.History, Icons.Outlined.History, "nav_activity")
}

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

@Composable
fun AutoSmsApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val sharedPrefs = remember {
        context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
    }

    var currentDestination by remember { mutableStateOf(AppDestination.HOME) }
    var showSimPicker by remember { mutableStateOf(false) }
    var showRecentCallers by remember { mutableStateOf(false) }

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
        mutableStateOf(
            sharedPrefs.getStringSet(AutoReplyStore.KEY_BLOCKLIST, emptySet())
                ?.toSet()
                .orEmpty()
        )
    }

    var missingPermissions by remember { mutableStateOf(AutoReplyStore.missingCorePermissions(context)) }
    var hasNotifications by remember { mutableStateOf(AutoReplyStore.hasNotificationPermission(context)) }
    var activityLogs by remember { mutableStateOf(AutoReplyStore.readLogs(context)) }
    var activeCooldownCount by remember { mutableIntStateOf(AutoReplyStore.countActiveCooldowns(context)) }
    var recentCallers by remember { mutableStateOf<List<RecentCaller>>(emptyList()) }

    fun refreshState() {
        missingPermissions = AutoReplyStore.missingCorePermissions(context)
        hasNotifications = AutoReplyStore.hasNotificationPermission(context)
        activityLogs = AutoReplyStore.readLogs(context)
        activeCooldownCount = AutoReplyStore.countActiveCooldowns(context)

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

        if (isEnabled && AutoReplyStore.hasCorePermissions(context)) {
            CallLogJobService.schedule(context)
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
            AutoReplyDispatcher.initializeCallLogCursor(context)
            CallLogJobService.schedule(context)
            scope.launch {
                snackbarHostState.showSnackbar("Auto-reply is now active")
            }
        } else {
            isEnabled = false
            sharedPrefs.edit().putBoolean(AutoReplyStore.KEY_IS_ENABLED, false).apply()
            CallLogJobService.cancel(context)
            val missing = AutoReplyStore.missingCorePermissions(context).joinToString(", ") {
                permissionLabel(it)
            }
            scope.launch {
                snackbarHostState.showSnackbar("Missing permission(s): $missing")
            }
        }
    }

    fun handleToggleEnabled(checked: Boolean) {
        if (checked) {
            val permissionsToRequest = AutoReplyStore.corePermissions.toMutableList()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        } else {
            isEnabled = false
            sharedPrefs.edit().putBoolean(AutoReplyStore.KEY_IS_ENABLED, false).apply()
            CallLogJobService.cancel(context)
            scope.launch {
                snackbarHostState.showSnackbar("Auto-reply paused")
            }
        }
    }

    fun handleAddBlockNumber(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        if (blocklist.contains(trimmed)) {
            scope.launch { snackbarHostState.showSnackbar("$trimmed is already excluded") }
            return
        }
        val updated = blocklist + trimmed
        blocklist = updated
        sharedPrefs.edit().putStringSet(AutoReplyStore.KEY_BLOCKLIST, updated).apply()
        scope.launch { snackbarHostState.showSnackbar("Excluded $trimmed") }
    }

    fun handleRemoveBlockNumber(number: String) {
        val updated = blocklist - number
        blocklist = updated
        sharedPrefs.edit().putStringSet(AutoReplyStore.KEY_BLOCKLIST, updated).apply()
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Removed $number",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                val restored = blocklist + number
                blocklist = restored
                sharedPrefs.edit().putStringSet(AutoReplyStore.KEY_BLOCKLIST, restored).apply()
            }
        }
    }

    fun handleResetCooldowns() {
        AutoReplyStore.clearCooldowns(context)
        AutoReplyStore.appendLog(context, "24-hour cooldowns cleared for testing")
        activityLogs = AutoReplyStore.readLogs(context)
        activeCooldownCount = AutoReplyStore.countActiveCooldowns(context)
        scope.launch {
            snackbarHostState.showSnackbar("24-hour cooldowns reset")
        }
    }

    fun handleClearLogs() {
        AutoReplyStore.clearLogs(context)
        activityLogs = emptyList()
        scope.launch {
            snackbarHostState.showSnackbar("Activity log cleared")
        }
    }

    // Back button returns to Home from secondary tabs
    BackHandler(enabled = currentDestination != AppDestination.HOME) {
        currentDestination = AppDestination.HOME
    }

    val missingNames = remember(missingPermissions) {
        missingPermissions.map { permissionLabel(it) }
    }
    val sortedBlocklist = remember(blocklist) {
        blocklist.toList().sorted()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    Column {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            AppDestination.entries.forEach { destination ->
                                val selected = currentDestination == destination
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        currentDestination = destination
                                        if (destination == AppDestination.ACTIVITY) {
                                            refreshState()
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                            contentDescription = destination.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = destination.label,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(destination.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (useRail) Modifier.padding(innerPadding)
                        else Modifier
                    )
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentDestination == destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    currentDestination = destination
                                    if (destination == AppDestination.ACTIVITY) {
                                        refreshState()
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                        contentDescription = destination.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = destination.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(destination.testTag)
                            )
                        }
                    }
                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val contentPadding = if (useRail) PaddingValues(0.dp) else innerPadding

                    AnimatedContent(
                        targetState = currentDestination,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val enterOffset = if (forward) 36 else -36
                            val exitOffset = if (forward) -36 else 36
                            (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { enterOffset }) togetherWith
                                (fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { exitOffset })
                        },
                        label = "destination_transition"
                    ) { destination ->
                        when (destination) {
                            AppDestination.HOME -> HomeScreen(
                                isEnabled = isEnabled,
                                missingPermissionNames = missingNames,
                                hasNotifications = hasNotifications,
                                smsMessage = smsMessage,
                                selectedSubscriptionId = selectedSubscriptionId,
                                activeSubscriptions = activeSubscriptions,
                                activeCooldownCount = activeCooldownCount,
                                onToggleEnabled = ::handleToggleEnabled,
                                onMessageChanged = {
                                    smsMessage = it
                                    sharedPrefs.edit().putString(AutoReplyStore.KEY_SMS_MESSAGE, it).apply()
                                },
                                onOpenSimPicker = { showSimPicker = true },
                                onOpenSettings = { openAppSettings(context) },
                                onResetCooldowns = ::handleResetCooldowns,
                                contentPadding = contentPadding
                            )

                            AppDestination.BLOCKLIST -> BlocklistScreen(
                                blocklist = sortedBlocklist,
                                onAddNumber = ::handleAddBlockNumber,
                                onRemoveNumber = ::handleRemoveBlockNumber,
                                onOpenRecentCallers = {
                                    recentCallers = AutoReplyStore.readRecentCallers(context)
                                    showRecentCallers = true
                                },
                                contentPadding = contentPadding
                            )

                            AppDestination.ACTIVITY -> ActivityScreen(
                                activityLogs = activityLogs,
                                activeCooldownCount = activeCooldownCount,
                                onRefresh = { refreshState() },
                                onClearLogs = ::handleClearLogs,
                                onResetCooldowns = ::handleResetCooldowns,
                                contentPadding = contentPadding
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSimPicker) {
        SimPickerBottomSheet(
            activeSubscriptions = activeSubscriptions,
            selectedSubscriptionId = selectedSubscriptionId,
            onSelect = { subId ->
                selectedSubscriptionId = subId
                sharedPrefs.edit().putInt(AutoReplyStore.KEY_SIM_SUB_ID, subId).apply()
                showSimPicker = false
            },
            onDismiss = { showSimPicker = false }
        )
    }

    if (showRecentCallers) {
        RecentCallersBottomSheet(
            recentCallers = recentCallers,
            blockedNumbers = blocklist,
            onPick = { number ->
                handleAddBlockNumber(number)
                showRecentCallers = false
            },
            onDismiss = { showRecentCallers = false }
        )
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
