package com.yuneko.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Виджет питомца: серия, искры, минуты фокуса за сегодня, привычки. Данные пишет Store при каждом сохранении. */
class YunekoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, build(context))
    }

    companion object {
        private const val PREFS = "yuneko_widget"

        /** Сохраняет сводку и обновляет виджеты на экране. */
        fun publish(ctx: Context, streak: Int, sparks: Int, minToday: Int, done: Int, total: Int, pet: String) {
            try {
                ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putInt("streak", streak).putInt("sparks", sparks).putInt("min", minToday)
                    .putInt("done", done).putInt("total", total).putString("pet", pet)
                    .apply()
                val m = AppWidgetManager.getInstance(ctx)
                val ids = m.getAppWidgetIds(ComponentName(ctx, YunekoWidget::class.java))
                for (id in ids) m.updateAppWidget(id, build(ctx))
            } catch (e: Exception) {
                // виджет не должен ронять приложение
            }
        }

        private fun build(ctx: Context): RemoteViews {
            val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val v = RemoteViews(ctx.packageName, R.layout.yuneko_widget)
            val total = sp.getInt("total", 0)
            v.setTextViewText(R.id.yw_pet, (sp.getString("pet", "🐱") ?: "🐱") + " yuneko")
            v.setTextViewText(R.id.yw_streak, "🔥 " + sp.getInt("streak", 0))
            v.setTextViewText(R.id.yw_sparks, "✨ " + sp.getInt("sparks", 0))
            v.setTextViewText(R.id.yw_min, sp.getInt("min", 0).toString() + " мин сегодня")
            v.setTextViewText(R.id.yw_habits, if (total > 0) "Привычки " + sp.getInt("done", 0) + " из " + total else "Открой yuneko")
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: Intent()
            v.setOnClickPendingIntent(R.id.yw_root, PendingIntent.getActivity(ctx, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            return v
        }
    }
}
