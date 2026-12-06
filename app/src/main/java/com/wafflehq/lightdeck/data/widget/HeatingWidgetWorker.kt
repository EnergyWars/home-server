package com.wafflehq.lightdeck.data.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.wafflehq.lightdeck.di.BackgroundEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit

private const val MODE_KEY = "mode"

private enum class HeatingWorkMode { SEND, REFRESH, PERIODIC }

class HeatingWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val task = EntryPointAccessors.fromApplication(applicationContext, BackgroundEntryPoint::class.java)
            .heatingWidgetTask()
        when (inputData.getString(MODE_KEY)) {
            HeatingWorkMode.SEND.name -> task.send()
            HeatingWorkMode.REFRESH.name -> task.refresh()
            else -> task.periodic()
        }
        return Result.success()
    }
}

class WorkManagerHeatingWorkScheduler(private val context: Context) : HeatingWorkScheduler {

    override fun send() = enqueue(HeatingWorkMode.SEND)

    override fun refresh() = enqueue(HeatingWorkMode.REFRESH)

    override fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<HeatingWidgetWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setInputData(workDataOf(MODE_KEY to HeatingWorkMode.PERIODIC.name))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun enqueue(mode: HeatingWorkMode) {
        val request = OneTimeWorkRequestBuilder<HeatingWidgetWorker>()
            .setInputData(workDataOf(MODE_KEY to mode.name))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(COMMAND_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private companion object {
        const val COMMAND_NAME = "heating-widget-command"
        const val PERIODIC_NAME = "heating-widget-periodic"
        const val PERIOD_MINUTES = 15L
    }
}
