package com.example

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.telephony.TelephonyManager

class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

            val preferences = context.getSharedPreferences("auto_reply_prefs", Context.MODE_PRIVATE)
            val isEnabled = preferences.getBoolean("is_enabled", false)
            if (!isEnabled) return

            var state = 0
            when (stateStr) {
                TelephonyManager.EXTRA_STATE_IDLE -> state = TelephonyManager.CALL_STATE_IDLE
                TelephonyManager.EXTRA_STATE_OFFHOOK -> state = TelephonyManager.CALL_STATE_OFFHOOK
                TelephonyManager.EXTRA_STATE_RINGING -> state = TelephonyManager.CALL_STATE_RINGING
            }

            onCallStateChanged(context, state, number)
        }
    }

    private fun onCallStateChanged(context: Context, state: Int, number: String?) {
        val prefs = context.getSharedPreferences("phone_state_tracker", Context.MODE_PRIVATE)
        val lastState = prefs.getInt("last_state", TelephonyManager.CALL_STATE_IDLE)
        var isIncoming = prefs.getBoolean("is_incoming", false)
        var savedNumber = prefs.getString("saved_number", null)

        if (lastState == state) {
            return
        }

        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                isIncoming = true
                if (number != null) {
                    savedNumber = number
                }
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (lastState != TelephonyManager.CALL_STATE_RINGING) {
                    isIncoming = false
                } else {
                    isIncoming = true
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (lastState == TelephonyManager.CALL_STATE_RINGING) {
                    // Missed call!
                    if (isIncoming && savedNumber != null) {
                        sendSms(context, savedNumber)
                    }
                }
                savedNumber = null
            }
        }

        prefs.edit()
            .putInt("last_state", state)
            .putBoolean("is_incoming", isIncoming)
            .putString("saved_number", savedNumber)
            .apply()
    }

    private fun sendSms(context: Context, number: String) {
        val preferences = context.getSharedPreferences("auto_reply_prefs", Context.MODE_PRIVATE)
        
        // 1. Check blocklist
        val blocklist = preferences.getStringSet("blocklist", emptySet()) ?: emptySet()
        val cleanNumber = number.replace(Regex("\\D"), "")
        // Check exact match or clean number match
        val isBlocked = blocklist.any { 
            it == number || it.replace(Regex("\\D"), "") == cleanNumber 
        }
        if (isBlocked) return

        // 2. Check 24-hour frequency limit
        val lastSent = preferences.getLong("last_sent_$cleanNumber", 0L)
        val now = System.currentTimeMillis()
        val oneDayInMillis = 24 * 60 * 60 * 1000L
        if (now - lastSent < oneDayInMillis) {
            return // Skip sending, already sent within 24 hours
        }

        val message = preferences.getString("sms_message", "I missed your call. I'll call you back later.") ?: return
        val subId = preferences.getInt("sim_subscription_id", -1)

        try {
            val smsManager = if (subId != -1) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    context.getSystemService(android.telephony.SubscriptionManager::class.java)
                        ?.let { SmsManager.getSmsManagerForSubscriptionId(subId) }
                        ?: context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(subId)
                }
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                action = "com.example.SMS_SENT"
                putExtra("number", number)
            }
            val pendingFlags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val sentPendingIntent = PendingIntent.getBroadcast(context, 0, sentIntent, pendingFlags)

            smsManager.sendTextMessage(number, null, message, sentPendingIntent, null)

            // Update last sent time to prevent sending again within 24 hours
            preferences.edit().putLong("last_sent_$cleanNumber", now).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
