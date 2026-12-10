package com.shadowparent.azan

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.Instant

object Notifier {
    private const val CHANNEL = "azan_v1"

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val c = NotificationChannel(CHANNEL, ctx.getString(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH)
        c.setSound(null, null) // the azan sound is played by AzanService, silent mode must really be silent
        c.enableVibration(false)
        c.description = ctx.getString(R.string.channel_desc)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(c)
    }

    fun id(p: Prayer) = 1000 + p.ordinal

    fun build(base: Context, p: Prayer, timeMs: Long, withStop: Boolean): Notification {
        val ctx = LocaleHelper.wrap(base)
        ensureChannel(ctx)
        val date = Instant.ofEpochMilli(timeMs).atZone(MYT).toLocalDate()
        val name = Dates.prayerName(ctx, p, date)
        val title = if (p == Prayer.SYURUK || p == Prayer.IMSAK) ctx.getString(R.string.notif_time_of, name)
        else ctx.getString(R.string.notif_prayer, name)
        val text = Dates.hm(timeMs) + " · " + Zones.byCode(Prefs.zone(ctx)).label
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("🕌 $title")
            .setContentText(text)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(true)
            .setAutoCancel(!withStop)
            .setOngoing(withStop)
        if (withStop) {
            val stop = PendingIntent.getService(
                ctx, 1, Intent(ctx, AzanService::class.java).setAction(AzanService.ACT_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            b.addAction(0, ctx.getString(R.string.notif_stop), stop)
        }
        return b.build()
    }

    fun show(ctx: Context, p: Prayer, timeMs: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try { NotificationManagerCompat.from(ctx).notify(id(p), build(ctx, p, timeMs, false)) } catch (e: SecurityException) { /* off */ }
    }
}

/** Plays the azan (alarm volume) and shows a notification with a Stop button. */
class AzanService : Service() {
    companion object { const val ACT_STOP = "com.shadowparent.azan.STOP" }

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var prayer = Prayer.FAJR
    private var timeMs = 0L
    private var finished = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACT_STOP) {
            finish()
            return START_NOT_STICKY
        }
        prayer = Prayer.fromKey(intent?.getStringExtra("p")) ?: Prayer.FAJR
        timeMs = intent?.getLongExtra("t", 0L)?.takeIf { it > 0 } ?: System.currentTimeMillis()
        val n = Notifier.build(this, prayer, timeMs, true)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(Notifier.id(prayer), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(Notifier.id(prayer), n)
        } catch (e: Exception) {
            Notifier.show(this, prayer, timeMs)
            stopSelf()
            return START_NOT_STICKY
        }
        play()
        handler.postDelayed({ finish() }, 6 * 60_000L)
        return START_NOT_STICKY
    }

    private fun play() {
        try {
            val saved = Prefs.soundUri(this)
            val uri: Uri = if (saved != null) Uri.parse(saved)
            else RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            mp.setDataSource(this, uri)
            mp.setOnCompletionListener { finish() }
            mp.setOnErrorListener { _, _, _ -> finish(); true }
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            finish()
        }
    }

    private fun finish() {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (e: Exception) { }
        try { player?.release() } catch (e: Exception) { }
        player = null
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH) else stopForeground(false)
        // the same notification stays, now without the Stop button
        Notifier.show(this, prayer, timeMs)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { player?.release() } catch (e: Exception) { }
        super.onDestroy()
    }
}
