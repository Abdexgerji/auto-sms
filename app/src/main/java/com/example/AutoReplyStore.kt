package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CallLog
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ActivityKind {
    SENT,
    FAILED,
    SKIPPED,
    SENDING,
    INFO
}

data class RecentCaller(
    val number: String,
    val cachedName: String?,
    val timestampMs: Long
) {
    fun formattedTime(): String {
        val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        return formatter.format(Date(timestampMs))
    }
}

data class SmsSegmentInfo(
    val charCount: Int,
    val segmentCount: Int,
    val perSegmentLimit: Int
)

data class ActivityLogEntry(
    val timestampMs: Long,
    val message: String,
    val isError: Boolean
) {
    val kind: ActivityKind
        get() = when {
            isError || message.startsWith("SMS failed") || message.startsWith("Failed") -> ActivityKind.FAILED
            message.startsWith("SMS sent") -> ActivityKind.SENT
            message.startsWith("Skipped") -> ActivityKind.SKIPPED
            message.contains("Sending SMS") || message.startsWith("Recovered") -> ActivityKind.SENDING
            else -> ActivityKind.INFO
        }

    fun formattedTime(): String {
        val formatter = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
        return formatter.format(Date(timestampMs))
    }

    fun shortTime(): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date(timestampMs))
    }
}

object AutoReplyStore {
    const val PREFS_NAME = "auto_reply_prefs"
    const val TRACKER_PREFS_NAME = "phone_state_tracker"
    const val ACTION_SMS_SENT = "com.example.SMS_SENT"

    const val KEY_IS_ENABLED = "is_enabled"
    const val KEY_SMS_MESSAGE = "sms_message"
    const val KEY_SIM_SUB_ID = "sim_subscription_id"
    const val KEY_BLOCKLIST = "blocklist"
    const val KEY_ACTIVITY_LOG = "activity_log"
    const val KEY_LAST_CALL_LOG_ID = "last_call_log_id"
    const val KEY_ENABLED_SINCE_MS = "enabled_since_ms"

    const val DEFAULT_MESSAGE = "I missed your call. I'll call you back later."
    const val ONE_DAY_MS = 24 * 60 * 60 * 1000L
    const val DEDUP_WINDOW_MS = 45 * 1000L
    private const val MAX_LOG_ENTRIES = 25

    val corePermissions = arrayOf(
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.SEND_SMS
    )

    fun hasCorePermissions(context: Context): Boolean {
        return corePermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun missingCorePermissions(context: Context): List<String> {
        return corePermissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun normalizeDigits(number: String): String {
        return number.replace(Regex("\\D"), "")
    }

    fun isNumberBlocked(context: Context, number: String, blocklist: Set<String>): Boolean {
        if (blocklist.isEmpty()) return false
        val cleanIncoming = normalizeDigits(number)
        val countryIso = try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkCountryIso?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
                ?: Locale.getDefault().country
        } catch (_: Exception) {
            Locale.getDefault().country
        }

        return blocklist.any { blocked ->
            if (blocked.isBlank()) return@any false
            if (blocked.trim() == number.trim()) return@any true
            val cleanBlocked = normalizeDigits(blocked)
            if (cleanBlocked.isNotEmpty() && cleanBlocked == cleanIncoming) return@any true
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PhoneNumberUtils.areSamePhoneNumber(blocked, number, countryIso)
                } else {
                    @Suppress("DEPRECATION")
                    PhoneNumberUtils.compare(context, blocked, number)
                }
            } catch (_: Exception) {
                false
            }
        }
    }

    fun clearCooldowns(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith("last_sent_") || it.startsWith("last_attempt_") }
            .forEach { editor.remove(it) }
        editor.commit()
    }

    fun appendLog(context: Context, message: String, isError: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = readLogs(context).toMutableList()
        existing.add(0, ActivityLogEntry(System.currentTimeMillis(), message, isError))
        val trimmed = existing.take(MAX_LOG_ENTRIES)
        val array = JSONArray()
        for (entry in trimmed) {
            val obj = JSONObject()
            obj.put("t", entry.timestampMs)
            obj.put("m", entry.message)
            obj.put("e", entry.isError)
            array.put(obj)
        }
        prefs.edit().putString(KEY_ACTIVITY_LOG, array.toString()).commit()
    }

    fun readLogs(context: Context): List<ActivityLogEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ACTIVITY_LOG, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        ActivityLogEntry(
                            timestampMs = obj.optLong("t", 0L),
                            message = obj.optString("m", ""),
                            isError = obj.optBoolean("e", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearLogs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_ACTIVITY_LOG).commit()
    }

    fun countActiveCooldowns(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cutoff = System.currentTimeMillis() - ONE_DAY_MS
        return prefs.all.entries.count { (key, value) ->
            key.startsWith("last_sent_") && (value as? Long ?: 0L) > cutoff
        }
    }

    fun calculateSmsSegments(message: String): SmsSegmentInfo {
        val isUnicode = message.any { it.code > 127 }
        val singleLimit = if (isUnicode) 70 else 160
        val multiLimit = if (isUnicode) 67 else 153
        val len = message.length
        val segments = when {
            len == 0 -> 1
            len <= singleLimit -> 1
            else -> ((len + multiLimit - 1) / multiLimit)
        }
        val currentLimit = if (segments == 1) singleLimit else multiLimit * segments
        return SmsSegmentInfo(
            charCount = len,
            segmentCount = segments,
            perSegmentLimit = currentLimit
        )
    }

    fun readRecentCallers(context: Context, limit: Int = 20): List<RecentCaller> {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALL_LOG
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        val seen = LinkedHashSet<String>()
        val results = mutableListOf<RecentCaller>()
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.DATE
        )

        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)

                while (cursor.moveToNext() && results.size < limit) {
                    val rawNumber = if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null
                    if (rawNumber.isNullOrBlank()) continue
                    val key = normalizeDigits(rawNumber).ifEmpty { rawNumber }
                    if (seen.add(key)) {
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null
                        val date = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        results.add(RecentCaller(rawNumber, name, date))
                    }
                }
            }
        } catch (_: SecurityException) {
            return emptyList()
        }

        return results
    }
}
