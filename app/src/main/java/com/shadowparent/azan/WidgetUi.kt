package com.shadowparent.azan

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import java.time.Instant
import java.time.LocalDate

class AzanWidget : AppWidgetProvider() {
    companion object { const val ACT_REFRESH = "com.shadowparent.azan.WIDGET_REFRESH" }

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        WidgetUi.update(context, mgr, ids, null)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACT_REFRESH) {
            val ctx = context.applicationContext
            val pending = goAsync()
            WidgetUi.updateAll(ctx, busy = true)
            Thread {
                try {
                    PrayerRepo.refresh(ctx, true)
                    Scheduler.scheduleAll(ctx)
                } catch (e: Exception) { /* offline: the old times stay */ }
                try { WidgetUi.updateAll(ctx) } finally { pending.finish() }
            }.start()
        }
    }
}

object WidgetUi {
    private val names = intArrayOf(R.id.w_n0, R.id.w_n1, R.id.w_n2, R.id.w_n3, R.id.w_n4)
    private val times = intArrayOf(R.id.w_t0, R.id.w_t1, R.id.w_t2, R.id.w_t3, R.id.w_t4)
    private val five = listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)

    fun updateAll(ctx: Context, busy: Boolean = false) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, AzanWidget::class.java))
        if (ids.isNotEmpty()) update(ctx, mgr, ids, if (busy) true else null)
    }

    fun update(base: Context, mgr: AppWidgetManager, ids: IntArray, busy: Boolean?) {
        val ctx = LocaleHelper.wrap(base.applicationContext)
        val lang = LocaleHelper.get(ctx)
        val data = PrayerStore.load(ctx)?.takeIf { it.zone == Prefs.zone(ctx) }
        val now = System.currentTimeMillis()
        val today = LocalDate.now(MYT)
        val day = data?.day(today)
        val next = nextPrayer(ctx, data, now)

        val v = RemoteViews(ctx.packageName, R.layout.widget_azan)
        if (next != null) {
            v.setTextViewText(R.id.w_next_label, ctx.getString(R.string.next_prefix, Dates.prayerName(ctx, next.prayer, next.date)))
            v.setTextViewText(R.id.w_next_time, Dates.hm(next.timeMs))
            v.setChronometerCountDown(R.id.w_count, true)
            v.setChronometer(R.id.w_count, SystemClock.elapsedRealtime() + (next.timeMs - now), null, true)
        } else {
            v.setTextViewText(R.id.w_next_label, ctx.getString(R.string.widget_no_data))
            v.setTextViewText(R.id.w_next_time, "--:--")
            v.setChronometer(R.id.w_count, SystemClock.elapsedRealtime(), null, false)
        }
        v.setTextViewText(R.id.w_dates, Dates.gregorian(lang, today, true) + " · " + Dates.hijri(lang, day, today))
        v.setTextViewText(R.id.w_place, if (busy == true) ctx.getString(R.string.widget_updating) else "📍 " + placeLabel(ctx))
        five.forEachIndexed { i, p ->
            v.setTextViewText(names[i], Dates.prayerName(ctx, p, today))
            v.setTextViewText(times[i], if (day != null) Dates.hm(day.t[p.ordinal]) else "--:--")
            val hot = next != null && next.prayer == p && next.date == today
            v.setTextColor(times[i], ctx.getColor(if (hot) R.color.w_accent else R.color.w_text))
            v.setTextColor(names[i], ctx.getColor(if (hot) R.color.w_accent else R.color.w_sub))
        }
        val last = Prefs.lastRefresh(ctx)
        v.setTextViewText(
            R.id.w_updated,
            if (busy == true) ctx.getString(R.string.widget_updating)
            else if (last > 0) ctx.getString(R.string.widget_updated, Instant.ofEpochMilli(last).atZone(MYT).let { "%02d:%02d".format(it.hour, it.minute) })
            else ""
        )

        val refresh = PendingIntent.getActivity(
            ctx, 10, Intent(ctx, RefreshActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        v.setOnClickPendingIntent(R.id.w_refresh, refresh)
        val open = PendingIntent.getActivity(
            ctx, 11, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        v.setOnClickPendingIntent(R.id.w_root, open)
        mgr.updateAppWidget(ids, v)
    }
}
