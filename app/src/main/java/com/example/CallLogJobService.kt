package com.example

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Battery-friendly JobService triggered by Android whenever the Call Log changes.
 * Catches instant missed calls that appear in the Phone app's Call Log even when
 * no PHONE_STATE RINGING broadcast reached the app.
 */
class CallLogJobService : JobService() {

    @Volatile
    private var workerThread: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val appContext = applicationContext
        workerThread = Thread {
            try {
                AutoReplyDispatcher.processNewMissedCallsFromCallLog(appContext, "Call Log")
            } catch (e: Exception) {
                Log.e(TAG, "Error processing Call Log trigger", e)
            } finally {
                val prefs = appContext.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
                if (prefs.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false)) {
                    schedule(appContext)
                }
                jobFinished(params, false)
            }
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        workerThread?.interrupt()
        return true
    }

    companion object {
        private const val TAG = "AutoSmsReply"
        private const val JOB_ID = 4102
        private const val UPDATE_DELAY_MS = 500L
        private const val MAX_DELAY_MS = 3_000L

        fun schedule(context: Context) {
            val prefs = context.getSharedPreferences(AutoReplyStore.PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(AutoReplyStore.KEY_IS_ENABLED, false)) return

            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_CALL_LOG
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            if (prefs.getLong(AutoReplyStore.KEY_LAST_CALL_LOG_ID, -1L) == -1L) {
                AutoReplyDispatcher.initializeCallLogCursor(context)
            }

            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val component = ComponentName(context, CallLogJobService::class.java)
            val triggerUri = JobInfo.TriggerContentUri(
                CallLog.Calls.CONTENT_URI,
                JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
            )
            val jobInfo = JobInfo.Builder(JOB_ID, component)
                .addTriggerContentUri(triggerUri)
                .setTriggerContentUpdateDelay(UPDATE_DELAY_MS)
                .setTriggerContentMaxDelay(MAX_DELAY_MS)
                .build()

            try {
                val result = scheduler.schedule(jobInfo)
                Log.d(TAG, "Scheduled CallLogJobService result=$result")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule CallLogJobService", e)
            }
        }

        fun cancel(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            scheduler.cancel(JOB_ID)
            Log.d(TAG, "Cancelled CallLogJobService")
        }
    }
}
