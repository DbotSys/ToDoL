package com.todol.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.todol.app.data.CalendarRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Refreshes the exam calendar in the background, every night around 03:00.
 * It never shows a notification: it only updates the saved copy that the exams tab reads.
 */
class ExamRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val fresh = withContext(Dispatchers.IO) { CalendarRepository(applicationContext).fetch() }
        // Offline or the server hiccuped: try again a few times tonight, then wait for the next night
        if (fresh == null && runAttemptCount < 3) return Result.retry()
        ExamRefresh.schedule(applicationContext, replace = true)
        return Result.success()
    }
}

object ExamRefresh {
    private const val WORK_NAME = "exam-refresh"

    /**
     * Queues the next run for 03:00. Called when the app opens (leaves an already queued run alone)
     * and by the worker itself when it finishes (replaces itself with tomorrow's run).
     */
    fun schedule(context: Context, replace: Boolean) {
        val request = OneTimeWorkRequestBuilder<ExamRefreshWorker>()
            .setInitialDelay(ExamSchedule.millisUntilNextRun(), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_NAME,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }
}
