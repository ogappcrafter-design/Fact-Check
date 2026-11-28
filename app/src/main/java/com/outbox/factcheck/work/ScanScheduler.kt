package com.outbox.factcheck.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object ScanScheduler {
    const val UNIQUE = "factcheck-scan"
    private const val NIGHTLY = "factcheck-nightly"

    fun scanNow(ctx: Context, rescanAll: Boolean, chargingOnly: Boolean) {
        val req = OneTimeWorkRequestBuilder<ScanWorker>()
            .setInputData(workDataOf(ScanWorker.KEY_RESCAN_ALL to rescanAll))
            .setConstraints(Constraints.Builder().setRequiresCharging(chargingOnly).build())
            .apply { if (!chargingOnly) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        // REPLACE clears any stale queued job that would otherwise block this one forever.
        WorkManager.getInstance(ctx).enqueueUniqueWork(UNIQUE, if (ScanEngine.isBusy) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE, req)
    }

    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(UNIQUE)

    fun setNightly(ctx: Context, on: Boolean) {
        val wm = WorkManager.getInstance(ctx)
        if (!on) { wm.cancelUniqueWork(NIGHTLY); return }
        val req = PeriodicWorkRequestBuilder<ScanWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .build()
        wm.enqueueUniquePeriodicWork(NIGHTLY, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
