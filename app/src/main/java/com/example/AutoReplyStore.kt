package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActivityLogEntry(
    val timestampMs: Long,
    val message: String,
    val isError: Boolean
) {
    fun formattedTime(): String {
        val formatter = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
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

    const val DEFAULT_MESSAGE = "I missed your call. I'll call you back later."
    const val ONE_DAY_MS = 24 * 60 * 60 * 1000L
    const val DEDUP_WINDOW_MS = 20 * 1000L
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
}
