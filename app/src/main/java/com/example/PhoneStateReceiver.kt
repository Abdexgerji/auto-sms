package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

class PhoneStateReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AutoSmsReply"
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
                isIncoming = true
                if (!number.isNullOrBlank()) {
                    savedNumber = number
                }
                prefs.edit()
                    .putInt("last_state", TelephonyManager.CALL_STATE_RINGING)
                    .putBoolean("is_incoming", true)
                    .putString("saved_number", savedNumber)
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
                val wasMissedCall = lastState == TelephonyManager.CALL_STATE_RINGING && isIncoming
                val wasAnsweredOrOutgoing = lastState == TelephonyManager.CALL_STATE_OFFHOOK
                val targetNumber = number ?: savedNumber

                // Always reset tracker state synchronously first.
                prefs.edit()
                    .putInt("last_state", TelephonyManager.CALL_STATE_IDLE)
                    .putBoolean("is_incoming", false)
                    .remove("saved_number")
                    .commit()

                val appContext = context.applicationContext
                if (wasMissedCall && !targetNumber.isNullOrBlank()) {
                    AutoReplyDispatcher.sendSms(appContext, targetNumber, "ringing")
                    return
                }

                // Also catch quick missed calls where RINGING was never delivered
                // or EXTRA_INCOMING_NUMBER was empty by checking newly added Call Log rows.
                if (wasMissedCall || !wasAnsweredOrOutgoing) {
                    val pendingResult = goAsync()
                    Thread {
                        try {
                            var found = AutoReplyDispatcher.processNewMissedCallsFromCallLog(
                                appContext,
                                "Call Log"
                            )
                            if (found == 0) {
                                Thread.sleep(CALL_LOG_RETRY_DELAY_MS)
                                found = AutoReplyDispatcher.processNewMissedCallsFromCallLog(
                                    appContext,
                                    "Call Log"
                                )
                            }
                            if (wasMissedCall && found == 0) {
                                AutoReplyStore.appendLog(
                                    appContext,
                                    "Missed call detected, but caller number was unavailable",
                                    isError = true
                                )
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Call Log fallback failed", e)
                        } finally {
                            pendingResult.finish()
                        }
                    }.start()
                }
            }
        }
    }
}
