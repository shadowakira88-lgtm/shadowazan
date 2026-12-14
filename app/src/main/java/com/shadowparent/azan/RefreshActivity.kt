package com.shadowparent.azan

import android.os.Bundle
import androidx.activity.ComponentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Opened by the widget's refresh button. It is see-through and closes by itself: the phone only gives the
 * location to an app that is on screen, so the widget opens this for a moment, finds the place, updates the
 * times and goes away.
 */
class RefreshActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ctx = applicationContext
        WidgetUi.updateAll(ctx, busy = true)
        scope.launch {
            try {
                var changed = false
                if (Prefs.autoLocation(ctx) && Qibla.hasLocationPermission(ctx)) {
                    val d = try { Locate.detect(ctx) } catch (e: Exception) { null }
                    val p = d?.place
                    if (p != null && (p.label != Prefs.place(ctx) || p.code != Prefs.zone(ctx))) {
                        Prefs.setZone(ctx, p.code, p.label)
                        changed = true
                    }
                }
                withContext(Dispatchers.IO) {
                    try { PrayerRepo.refresh(ctx, true) } catch (e: Exception) { /* offline: the saved times stay */ }
                }
                Scheduler.scheduleAll(ctx)
            } finally {
                WidgetUi.updateAll(ctx)
                finish()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
