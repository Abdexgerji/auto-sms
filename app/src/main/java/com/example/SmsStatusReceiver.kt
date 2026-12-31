package com.example

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat

class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AutoReplyStore.ACTION_SMS_SENT) return

        val number = intent.getStringExtra("number") ?: "Unknown"
        val cleanNumber = intent.getStringExtra("clean_number") ?: AutoReplyStore.normalizeDigits(number)
        val isLastPart = intent.getBooleanExtra("is_last_part", true)
        val success = resultCode == Activity.RESULT_OK

        if (success) {
            if (cleanNumber.isNotEmpty()) {
                val prefs = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putLong("last_sent_$cleanNumber", System.currentTimeMillis()).commit()
            }
            if (isLastPart) {
                AutoReplyStore.appendLog(context, "SMS sent to $number")
                showCustomNotification(
                    context,
                    "Auto-Reply Sent",
                    "Successfully sent SMS to $number"
                )
            }
        } else {
            val reason = describeErrorCode(resultCode)
            AutoReplyStore.appendLog(
                context,
                "SMS failed to $number: $reason",
                isError = true
            )
            showCustomNotification(
                context,
                "Auto-Reply Failed",
                "Failed to send SMS to $number ($reason)."
            )
        }
    }

    private fun describeErrorCode(code: Int): String {
        return when (code) {
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Generic failure — check balance or carrier"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Radio off / Airplane mode"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Invalid message format (null PDU)"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "SMS rate limit exceeded"
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "Short code not allowed"
            SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED -> "Short code blocked"
            SmsManager.RESULT_ERROR_FDN_CHECK_FAILURE -> "Fixed dialing restriction"
            else -> "Error code $code"
        }
    }

    companion object {
        private const val CHANNEL_ID = "sms_status_channel"

        fun showCustomNotification(context: Context, title: String, text: String) {
            if (!AutoReplyStore.hasNotificationPermission(context)) return

            try {
                val notificationManager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "SMS Delivery Status",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                    notificationManager.createNotificationChannel(channel)
                }

                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .build()

                notificationManager.notify(
                    (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
                    notification
                )
            } catch (_: SecurityException) {
                // Notification permission denied or revoked.
            }
        }
    }
}
