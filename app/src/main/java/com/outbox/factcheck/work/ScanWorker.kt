package com.outbox.factcheck.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object {
        const val KEY_RESCAN_ALL = "rescanAll"
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(Notifier.PROGRESS_ID, Notifier.progress(applicationContext, "Fact Check", "Getting ready…", 0f), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        runCatching { setForeground(getForegroundInfo()) }
        ScanEngine.run(applicationContext, inputData.getBoolean(KEY_RESCAN_ALL, false), { isStopped }) { title, text, fraction ->
            runCatching { setForeground(ForegroundInfo(Notifier.PROGRESS_ID, Notifier.progress(applicationContext, title, text, fraction), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)) }
            setProgress(workDataOf("fraction" to fraction))
        }
        // If the in-app runner already has the scan, run() returns false — not a failure either way.
        Result.success()
    }
}
