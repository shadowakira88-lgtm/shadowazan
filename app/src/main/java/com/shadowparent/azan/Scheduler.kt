package com.shadowparent.azan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.time.LocalDate

/** Sets exactly one alarm: the next prayer time that is not switched off. Every alarm sets the next one. */
object Scheduler {
    const val ACT_PRAYER = "com.shadowparent.azan.PRAYER"
    const val ACT_DAILY = "com.shadowparent.azan.DAILY"

    private fun am(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pi(ctx: Context, action: String, code: Int, p: Prayer?, t: Long): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).setAction(action)
        if (p != null) i.putExtra("p", p.key).putExtra("t", t)
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun setAt(ctx: Context, at: Long, pi: PendingIntent) {
        val a = am(ctx)
        try {
            if (android.os.Build.VERSION.SDK_INT < 31 || a.canScheduleExactAlarms()) {
                a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun scheduleAll(ctx: Context) {
        scheduleNext(ctx)
        scheduleDaily(ctx)
    }

    fun scheduleNext(ctx: Context) {
        val data = PrayerStore.load(ctx)
        val now = System.currentTimeMillis()
        var best: Triple<Prayer, Long, Unit>? = null
        if (data != null) {
            loop@ for (d in data.days.sortedBy { it.date }) {
                for (p in Prayer.entries) {
                    if (Prefs.mode(ctx, p) == Mode.OFF) continue
                    val t = d.millis(p)
                    if (t > now + 500) { best = Triple(p, t, Unit); break@loop }
                }
            }
        }
        val old = pi(ctx, ACT_PRAYER, 1, null, 0L)
        if (best == null) {
            am(ctx).cancel(old)
            return
        }
        setAt(ctx, best.second, pi(ctx, ACT_PRAYER, 1, best.first, best.second))
    }

    /** Shortly after midnight: new date on the widget, and a chance to top up the month data. */
    private fun scheduleDaily(ctx: Context) {
        val next = LocalDate.now(MYT).plusDays(1).atStartOfDay(MYT).toInstant().toEpochMilli() + 30_000L
        setAt(ctx, next, pi(ctx, ACT_DAILY, 2, null, 0L))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        when (intent.action) {
            Scheduler.ACT_PRAYER -> {
                val p = Prayer.fromKey(intent.getStringExtra("p"))
                val t = intent.getLongExtra("t", 0L)
                if (p != null && t != Prefs.lastFired(ctx)) {
                    Prefs.setLastFired(ctx, t)
                    val late = System.currentTimeMillis() - t > 10 * 60_000L
                    when (Prefs.mode(ctx, p)) {
                        Mode.SOUND -> if (late) Notifier.show(ctx, p, t) else startAzan(ctx, p, t)
                        Mode.SILENT -> Notifier.show(ctx, p, t)
                        Mode.OFF -> {}
                    }
                }
                Scheduler.scheduleNext(ctx)
                WidgetUi.updateAll(ctx)
            }
            Scheduler.ACT_DAILY -> {
                Scheduler.scheduleAll(ctx)
                WidgetUi.updateAll(ctx)
                val pending = goAsync()
                Thread {
                    try {
                        PrayerRepo.refresh(ctx, false)
                        Scheduler.scheduleNext(ctx)
                        WidgetUi.updateAll(ctx)
                    } catch (e: Exception) { /* offline */ } finally { pending.finish() }
                }.start()
            }
        }
    }

    private fun startAzan(ctx: Context, p: Prayer, t: Long) {
        try {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, AzanService::class.java).putExtra("p", p.key).putExtra("t", t)
            )
        } catch (e: Exception) {
            // the system did not allow a sound service now: the notification still tells the time
            Notifier.show(ctx, p, t)
        }
    }
}

/** After a restart, an app update, or a clock / time zone change the alarms are set again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        Scheduler.scheduleAll(ctx)
        WidgetUi.updateAll(ctx)
    }
}
