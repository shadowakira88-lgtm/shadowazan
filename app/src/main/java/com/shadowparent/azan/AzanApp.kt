package com.shadowparent.azan

import android.app.Application
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class AzanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UpdateManager.start(this, BuildConfig.GITHUB_REPO, BuildConfig.UPDATE_ASSET, BuildConfig.VERSION_CODE)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "azan_refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(12, TimeUnit.HOURS).build()
        )
        Scheduler.scheduleAll(this)
    }
}

/** Keeps the times on the phone fresh and the alarms and widget in step. */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        try { PrayerRepo.refresh(ctx, false) } catch (e: Exception) { /* offline */ }
        Scheduler.scheduleAll(ctx)
        WidgetUi.updateAll(ctx)
        return Result.success()
    }
}
