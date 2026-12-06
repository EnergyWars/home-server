package com.wafflehq.lightdeck.data.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wafflehq.lightdeck.di.BackgroundEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit

class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, BackgroundEntryPoint::class.java)
            .widgetRefreshTask()
            .run()
        return Result.success()
    }
}

class WorkManagerWidgetRefreshScheduler(private val context: Context) : WidgetRefreshScheduler {

    override fun ensureRunning() = enqueue(ExistingWorkPolicy.KEEP, 0L)

    override fun refreshIn(delayMillis: Long) = enqueue(ExistingWorkPolicy.REPLACE, delayMillis)

    override fun scheduleNext() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE, WidgetRefreshScheduler.INTERVAL_MILLIS)

    private fun enqueue(policy: ExistingWorkPolicy, delayMillis: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request(delayMillis))
    }

    private fun request(delayMillis: Long): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()

    private companion object {
        const val NAME = "widget-refresh"
    }
}
