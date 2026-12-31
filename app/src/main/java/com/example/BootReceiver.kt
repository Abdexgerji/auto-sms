package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false) &&
                AutoReplyStore.hasCorePermissions(context)
            ) {
                CallLogJobService.schedule(context)
            }
        }
    }
}
