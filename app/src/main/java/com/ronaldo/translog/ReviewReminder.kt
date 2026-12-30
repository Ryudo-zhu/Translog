package com.ronaldo.translog

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.util.Calendar

/**
 * Daily review reminder (inexact alarm, battery friendly).
 * The page owns the data, so it sends a summary through Bridge.sync, stored in [PREFS].
 */
object ReviewReminder {

    const val PREFS = "translog_sync"
    private const val CHANNEL_ID = "translog_review"
    private const val NOTIF_ID = 2
    private const val REQUEST_CODE = 10
    const val ACTION_REMIND = "com.ronaldo.translog.action.REMIND"

    private fun data(context: Context): JSONObject = try {
        JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", null) ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context)
        am.cancel(pi)
        val hour = data(context).optInt("remind", 19)
        if (hour !in 0..23) return

        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, next.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMIND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Words waiting now: due reviews plus today's remaining new words. */
    private fun waiting(d: JSONObject): Int {
        val now = System.currentTimeMillis()
        var due = 0
        d.optJSONArray("dues")?.let { arr ->
            for (i in 0 until arr.length()) if (arr.optLong(i) <= now) due++
        }
        val newCount = d.optInt("newCount", 0)
        val npd = d.optInt("npd", 15)
        val newToday = if (d.optLong("newDay") == startOfToday()) d.optInt("newToday", 0) else 0
        return due + minOf(newCount, maxOf(0, npd - newToday))
    }

    fun showIfNeeded(context: Context) {
        val d = data(context)
        val count = waiting(d)
        if (count <= 0) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Review reminders", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context,
            11,
            Intent(context, MainActivity::class.java)
                .putExtra(WebActivity.EXTRA_TAB, WebActivity.TAB_REVIEW)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val streak = d.optInt("streak", 0)
        val text = if (streak > 0) "Keep your $streak-day streak going." else "A few minutes is enough."
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_translog)
            .setContentTitle(if (count == 1) "1 word to review" else "$count words to review")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NOTIF_ID, notification)
        } catch (e: SecurityException) {
            // Notification permission was revoked.
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReviewReminder.ACTION_REMIND -> ReviewReminder.showIfNeeded(context)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ReviewReminder.schedule(context)
        }
    }
}
