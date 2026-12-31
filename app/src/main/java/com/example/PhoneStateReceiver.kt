package com.example

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CallLog
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat

class PhoneStateReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AutoSmsReply"
        private const val CALL_LOG_LOOKBACK_MS = 90_000L
        private const val CALL_LOG_RETRY_DELAY_MS = 1_500L
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            ?.takeIf { it.isNotBlank() }

        val preferences = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
        val isEnabled = preferences.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false)
        if (!isEnabled) {
            Log.d(TAG, "Ignoring phone state ($stateStr): auto-reply disabled")
            return
        }

        val state = when (stateStr) {
            TelephonyManager.EXTRA_STATE_IDLE -> TelephonyManager.CALL_STATE_IDLE
            TelephonyManager.EXTRA_STATE_OFFHOOK -> TelephonyManager.CALL_STATE_OFFHOOK
            TelephonyManager.EXTRA_STATE_RINGING -> TelephonyManager.CALL_STATE_RINGING
            else -> return
        }

        Log.d(TAG, "PHONE_STATE=$stateStr number=${number ?: "null"}")
        onCallStateChanged(context, state, number)
    }

    private fun onCallStateChanged(context: Context, state: Int, number: String?) {
        val prefs = context.getSharedPreferences(AutoReplyStore.TRACKER_PREFS_NAME, Context.MODE_PRIVATE)
        val lastState = prefs.getInt("last_state", TelephonyManager.CALL_STATE_IDLE)
        var isIncoming = prefs.getBoolean("is_incoming", false)
        var savedNumber = prefs.getString("saved_number", null)?.takeIf { it.isNotBlank() }

        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                // On Android 9+, the first RINGING broadcast often has a null number,
                // followed immediately by a second RINGING broadcast with the number.
                // Never return early here if a new non-blank number arrives.
                isIncoming = true
                if (!number.isNullOrBlank()) {
                    savedNumber = number
                }
                prefs.edit()
                    .putInt("last_state", TelephonyManager.CALL_STATE_RINGING)
                    .putBoolean("is_incoming", true)
                    .putString("saved_number", savedNumber)
                    .putLong("ringing_started_at", System.currentTimeMillis())
                    .commit()
            }

            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (lastState == TelephonyManager.CALL_STATE_OFFHOOK) return
                isIncoming = lastState == TelephonyManager.CALL_STATE_RINGING
                prefs.edit()
                    .putInt("last_state", TelephonyManager.CALL_STATE_OFFHOOK)
                    .putBoolean("is_incoming", isIncoming)
                    .putString("saved_number", savedNumber)
                    .commit()
            }

            TelephonyManager.CALL_STATE_IDLE -> {
                val ringingStartedAt = prefs.getLong("ringing_started_at", 0L)
                val wasMissedCall = lastState == TelephonyManager.CALL_STATE_RINGING && isIncoming
                val targetNumber = number ?: savedNumber

                // Always reset tracker state synchronously first.
                prefs.edit()
                    .putInt("last_state", TelephonyManager.CALL_STATE_IDLE)
                    .putBoolean("is_incoming", false)
                    .remove("saved_number")
                    .remove("ringing_started_at")
                    .commit()

                if (!wasMissedCall) return

                if (!targetNumber.isNullOrBlank()) {
                    sendSms(context.applicationContext, targetNumber)
                } else {
                    // Fallback to Call Log when EXTRA_INCOMING_NUMBER wasn't provided by Android.
                    val pendingResult = goAsync()
                    val appContext = context.applicationContext
                    Thread {
                        try {
                            val resolved = findRecentMissedCallNumber(appContext, ringingStartedAt)
                                ?: run {
                                    Thread.sleep(CALL_LOG_RETRY_DELAY_MS)
                                    findRecentMissedCallNumber(appContext, ringingStartedAt)
                                }
                            if (!resolved.isNullOrBlank()) {
                                AutoReplyStore.appendLog(
                                    appContext,
                                    "Recovered caller $resolved from Call Log"
                                )
                                sendSms(appContext, resolved)
                            } else {
                                AutoReplyStore.appendLog(
                                    appContext,
                                    "Missed call detected, but caller number was unavailable (check Call Log permission or hidden Caller ID)",
                                    isError = true
                                )
                                SmsStatusReceiver.showCustomNotification(
                                    appContext,
                                    "Auto-Reply Skipped",
                                    "Missed call detected, but could not read the caller number."
                                )
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Call Log fallback failed", e)
                            AutoReplyStore.appendLog(
                                appContext,
                                "Call Log lookup failed: ${e.message}",
                                isError = true
                            )
                        } finally {
                            pendingResult.finish()
                        }
                    }.start()
                }
            }
        }
    }

    private fun findRecentMissedCallNumber(context: Context, ringingStartedAt: Long): String? {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALL_LOG
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }

        val sinceTime = if (ringingStartedAt > 0L) {
            ringingStartedAt - 10_000L
        } else {
            System.currentTimeMillis() - CALL_LOG_LOOKBACK_MS
        }

        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE
        )
        val selection = "${CallLog.Calls.DATE} >= ? AND (${CallLog.Calls.TYPE} = ? OR ${CallLog.Calls.TYPE} = ?)"
        val selectionArgs = arrayOf(
            sinceTime.toString(),
            CallLog.Calls.MISSED_TYPE.toString(),
            CallLog.Calls.REJECTED_TYPE.toString()
        )
        val sortOrder = "${CallLog.Calls.DATE} DESC"

        return try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    if (numberIdx >= 0) {
                        cursor.getString(numberIdx)?.takeIf { it.isNotBlank() }
                    } else null
                } else null
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "READ_CALL_LOG denied", e)
            null
        }
    }

    private fun sendSms(context: Context, number: String) {
        val preferences = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
        val cleanNumber = AutoReplyStore.normalizeDigits(number)

        if (cleanNumber.isEmpty()) {
            AutoReplyStore.appendLog(context, "Skipped: invalid/private number ($number)", isError = true)
            return
        }

        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            AutoReplyStore.appendLog(context, "Failed for $number: SEND_SMS permission missing", isError = true)
            SmsStatusReceiver.showCustomNotification(
                context,
                "Auto-Reply Failed",
                "SEND_SMS permission is missing. Open the app to grant it."
            )
            return
        }

        // 1. Check blocklist
        val blocklist = preferences.getStringSet(AutoReplyStore.KEY_BLOCKLIST, emptySet()) ?: emptySet()
        if (AutoReplyStore.isNumberBlocked(context, number, blocklist)) {
            AutoReplyStore.appendLog(context, "Skipped $number: on blocklist")
            return
        }

        // 2. Check short dedup window (avoids duplicate broadcasts firing twice)
        val now = System.currentTimeMillis()
        val lastAttempt = preferences.getLong("last_attempt_$cleanNumber", 0L)
        if (now - lastAttempt < AutoReplyStore.DEDUP_WINDOW_MS) {
            Log.d(TAG, "Skipping duplicate attempt for $number")
            return
        }

        // 3. Check 24-hour cooldown (recorded only when SMS actually sends successfully)
        val lastSent = preferences.getLong("last_sent_$cleanNumber", 0L)
        if (now - lastSent < AutoReplyStore.ONE_DAY_MS) {
            AutoReplyStore.appendLog(context, "Skipped $number: already replied within 24 hours")
            return
        }

        val message = preferences.getString(AutoReplyStore.KEY_SMS_MESSAGE, AutoReplyStore.DEFAULT_MESSAGE)
            ?.trim()
            .orEmpty()
        if (message.isEmpty()) {
            AutoReplyStore.appendLog(context, "Skipped $number: reply message is empty", isError = true)
            return
        }

        val subId = preferences.getInt(AutoReplyStore.KEY_SIM_SUB_ID, -1)

        try {
            val smsManager = resolveSmsManager(context, subId)
            val parts = smsManager.divideMessage(message)

            val requestCodeBase = ((cleanNumber.hashCode() and 0x0FFFFFFF) + (now % 1000).toInt())
            val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                action = AutoReplyStore.ACTION_SMS_SENT
                putExtra("number", number)
                putExtra("clean_number", cleanNumber)
            }
            val pendingFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

            if (parts.size > 1) {
                val sentIntents = ArrayList<PendingIntent>(parts.size)
                parts.indices.forEach { index ->
                    val partIntent = Intent(sentIntent).apply {
                        putExtra("is_last_part", index == parts.lastIndex)
                    }
                    sentIntents.add(
                        PendingIntent.getBroadcast(context, requestCodeBase + index, partIntent, pendingFlags)
                    )
                }
                smsManager.sendMultipartTextMessage(number, null, parts, sentIntents, null)
            } else {
                val sentPendingIntent = PendingIntent.getBroadcast(context, requestCodeBase, sentIntent, pendingFlags)
                smsManager.sendTextMessage(number, null, message, sentPendingIntent, null)
            }

            preferences.edit().putLong("last_attempt_$cleanNumber", now).commit()
            AutoReplyStore.appendLog(context, "Missed call from $number -> Sending SMS...")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch SMS to $number", e)
            AutoReplyStore.appendLog(
                context,
                "Failed to send SMS to $number: ${e.message ?: e.javaClass.simpleName}",
                isError = true
            )
            SmsStatusReceiver.showCustomNotification(
                context,
                "Auto-Reply Failed",
                "Could not send SMS to $number: ${e.message ?: "Unknown error"}"
            )
        }
    }

    private fun resolveSmsManager(context: Context, subId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val defaultManager = context.getSystemService(SmsManager::class.java)
            if (subId != -1) {
                try {
                    defaultManager.createForSubscriptionId(subId)
                } catch (e: Exception) {
                    Log.w(TAG, "Falling back to default SmsManager for subId=$subId", e)
                    defaultManager
                }
            } else {
                defaultManager
            }
        } else {
            @Suppress("DEPRECATION")
            if (subId != -1) {
                SmsManager.getSmsManagerForSubscriptionId(subId)
            } else {
                SmsManager.getDefault()
            }
        }
    }
}
