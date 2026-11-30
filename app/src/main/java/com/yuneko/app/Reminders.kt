package com.yuneko.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.util.Calendar

/**
 * Напоминания о привычках: раз в сутки в выбранное время. Используются неточные будильники
 * (setAndAllowWhileIdle), поэтому уведомление может прийти с задержкой в несколько минут,
 * зато не нужно разрешение на точные будильники.
 */
object Reminders {
    private const val CH = "yuneko_remind"
    private const val PREF_KEYS = "rem_keys"

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CH, "Напоминания о привычках", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun pending(ctx: Context, habitId: String, name: String, hm: String): PendingIntent {
        val i = Intent(ctx, RemindReceiver::class.java)
            .putExtra("id", habitId).putExtra("name", name).putExtra("hm", hm)
        return PendingIntent.getBroadcast(ctx, habitId.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun nextTime(hm: String): Long? {
        val p = hm.split(":")
        val h = p.getOrNull(0)?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.toIntOrNull() ?: return null
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    fun schedule(ctx: Context, habitId: String, name: String, hm: String) {
        val t = nextTime(hm) ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pending(ctx, habitId, name, hm))
    }

    /** Читает привычки из сохранённого состояния и заново ставит все будильники. */
    fun rescheduleAll(ctx: Context) {
        try {
            val app = ctx.applicationContext
            val prefs = app.getSharedPreferences("yuneko", Context.MODE_PRIVATE)
            val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val old = prefs.getStringSet(PREF_KEYS, emptySet()) ?: emptySet()
            old.forEach { am.cancel(pending(app, it, "", "")) }
            val raw = prefs.getString("state", null) ?: return
            val arr = JSONObject(raw).optJSONArray("habits") ?: return
            val keys = HashSet<String>()
            for (i in 0 until arr.length()) {
                val h = arr.getJSONObject(i)
                val hm = h.optString("remind", "")
                if (hm.isEmpty()) continue
                val id = h.getString("id")
                schedule(app, id, h.optString("name", ""), hm)
                keys.add(id)
            }
            prefs.edit().putStringSet(PREF_KEYS, keys).apply()
        } catch (e: Exception) {
            // напоминания не должны ронять приложение
        }
    }

    fun isDoneToday(ctx: Context, habitId: String): Boolean = try {
        val raw = ctx.getSharedPreferences("yuneko", Context.MODE_PRIVATE).getString("state", null)
        val a = raw?.let { JSONObject(it).optJSONObject("checks")?.optJSONArray(dayKey()) }
        var found = false
        if (a != null) for (i in 0 until a.length()) if (a.optString(i) == habitId) found = true
        found
    } catch (e: Exception) {
        false
    }

    fun notify(ctx: Context, habitId: String, name: String) {
        ensureChannel(ctx)
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: Intent()
        val pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("yuneko")
            .setContentText("Пора: $name")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(habitId.hashCode(), n)
        } catch (e: SecurityException) {
            // разрешение на уведомления не выдано
        }
    }
}

class RemindReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val name = intent.getStringExtra("name") ?: ""
        val hm = intent.getStringExtra("hm") ?: return
        if (!Reminders.isDoneToday(context, id)) Reminders.notify(context, id, name)
        Reminders.schedule(context, id, name, hm)   // на завтра
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.rescheduleAll(context)
    }
}
