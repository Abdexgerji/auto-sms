package com.example

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CallLog
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat

object AutoReplyDispatcher {
    private const val TAG = "AutoSmsReply"

    /**
     * Snapshots the current highest Call Log _ID so enabling the service or
     * upgrading the app never replies to older missed calls.
     */
    @Synchronized
    fun initializeCallLogCursor(context: Context) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALL_LOG
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val prefs = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
        val maxId = queryMaxCallLogId(context)
        prefs.edit()
            .putLong(AutoReplyStore.KEY_LAST_CALL_LOG_ID, maxId)
            .putLong(AutoReplyStore.KEY_ENABLED_SINCE_MS, System.currentTimeMillis())
            .commit()
        Log.d(TAG, "Initialized Call Log cursor at _id=$maxId")
    }

    /**
     * Inspects Call Log entries created after the last processed _ID and triggers
     * an auto-reply for any new missed or rejected call. Safe to call from both
     * PhoneStateReceiver and CallLogJobService without causing duplicate sends.
     */
    @Synchronized
    fun processNewMissedCallsFromCallLog(context: Context, sourceLabel: String): Int {
        val prefs = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false)) return 0

        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALL_LOG
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return 0
        }

        val lastSeenId = prefs.getLong(AutoReplyStore.KEY_LAST_CALL_LOG_ID, -1L)
        if (lastSeenId == -1L) {
            // First time tracking Call Log — baseline without replying to past calls.
            initializeCallLogCursor(context)
            return 0
        }

        val newMissedNumbers = LinkedHashSet<String>()
        var highestSeenId = lastSeenId

        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE
        )
        val selection = "${CallLog.Calls._ID} > ?"
        val selectionArgs = arrayOf(lastSeenId.toString())
        val sortOrder = "${CallLog.Calls._ID} ASC"

        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CallLog.Calls._ID)
                val numberIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)

                while (cursor.moveToNext()) {
                    val rowId = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                    if (rowId > highestSeenId) {
                        highestSeenId = rowId
                    }
                    val callType = if (typeIdx >= 0) cursor.getInt(typeIdx) else -1
                    val isMissedOrRejected =
                        callType == CallLog.Calls.MISSED_TYPE || callType == CallLog.Calls.REJECTED_TYPE
                    if (isMissedOrRejected && numberIdx >= 0) {
                        val number = cursor.getString(numberIdx)?.takeIf { it.isNotBlank() }
                        if (number != null) {
                            newMissedNumbers.add(number)
                        } else {
                            AutoReplyStore.appendLog(
                                context,
                                "Missed call logged without a caller number (private/hidden)",
                                isError = true
                            )
                        }
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "READ_CALL_LOG denied during Call Log scan", e)
            return 0
        }

        if (highestSeenId > lastSeenId) {
            prefs.edit().putLong(AutoReplyStore.KEY_LAST_CALL_LOG_ID, highestSeenId).commit()
        }

        var processed = 0
        for (number in newMissedNumbers) {
            sendSms(context, number, sourceLabel)
            processed++
        }
        return processed
    }

    @Synchronized
    fun sendSms(context: Context, number: String, sourceLabel: String) {
        val preferences = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false)) return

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

        // 2. Short dedup window prevents PhoneStateReceiver and CallLogJobService from double-sending.
        val now = System.currentTimeMillis()
        val lastAttempt = preferences.getLong("last_attempt_$cleanNumber", 0L)
        if (now - lastAttempt < AutoReplyStore.DEDUP_WINDOW_MS) {
            Log.d(TAG, "Skipping duplicate trigger ($sourceLabel) for $number")
            return
        }

        // 3. 24-hour cooldown (recorded only when SMS actually sends successfully).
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
                val sentPendingIntent =
                    PendingIntent.getBroadcast(context, requestCodeBase, sentIntent, pendingFlags)
                smsManager.sendTextMessage(number, null, message, sentPendingIntent, null)
            }

            preferences.edit().putLong("last_attempt_$cleanNumber", now).commit()
            AutoReplyStore.appendLog(context, "Missed call ($sourceLabel) from $number -> Sending SMS...")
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

    private fun queryMaxCallLogId(context: Context): Long {
        return try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID),
                null,
                null,
                "${CallLog.Calls._ID} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            } ?: 0L
        } catch (e: SecurityException) {
            Log.e(TAG, "READ_CALL_LOG denied reading max _ID", e)
            0L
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
