package com.outbox.factcheck.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.outbox.factcheck.MainActivity
import com.outbox.factcheck.R
import com.outbox.factcheck.data.MediaRecord

object Notifier {
    const val CH_FLAGS = "flags"
    const val CH_PROGRESS = "progress"
    const val PROGRESS_ID = 4100
    private const val SUMMARY_ID = 4101
    private const val GROUP = "factcheck_flags"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_FLAGS, "Flagged files", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Something worth a second look was found"
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Scan progress", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows while a scan is running"
            setShowBadge(false)
        })
    }

    private fun canPost(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context, recordId: String?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            recordId?.let { putExtra(MainActivity.EXTRA_RECORD, it) }
            putExtra(MainActivity.EXTRA_OPEN_REVIEW, true)
        }
        return PendingIntent.getActivity(ctx, recordId?.hashCode() ?: 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun publicStub(ctx: Context) = NotificationCompat.Builder(ctx, CH_FLAGS)
        .setSmallIcon(R.drawable.ic_stat_flag)
        .setContentTitle("Fact Check")
        .setContentText("Scan update")
        .build()

    fun progress(ctx: Context, title: String, text: String, fraction: Float): android.app.Notification =
        NotificationCompat.Builder(ctx, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_flag)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(1000, (fraction * 1000).toInt().coerceIn(0, 1000), fraction <= 0f)
            .setContentIntent(openApp(ctx, null))
            .setColor(0xFF38F2FF.toInt())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicStub(ctx))
            .build()

    fun flagged(ctx: Context, r: MediaRecord) {
        if (!canPost(ctx)) return
        val thumb = r.hits.firstOrNull()?.imagePath?.let { p ->
            runCatching { BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull()
        }
        val why = r.reasons.take(2).joinToString(" • ") { it.text }
        val b = NotificationCompat.Builder(ctx, CH_FLAGS)
            .setSmallIcon(R.drawable.ic_stat_flag)
            .setContentTitle("Check this one · score ${r.score}")
            .setContentText("${r.name} — $why")
            .setStyle(
                if (thumb != null) NotificationCompat.BigPictureStyle().bigPicture(thumb).setSummaryText(why)
                else NotificationCompat.BigTextStyle().bigText("${r.name}\n$why")
            )
            .setLargeIcon(thumb)
            .setGroup(GROUP)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(ctx, r.id))
            .setColor(0xFFFF3D9A.toInt())
            // Lock screen shows nothing about what was found.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicStub(ctx))
        runCatching { NotificationManagerCompat.from(ctx).notify(r.id.hashCode(), b.build()) }
    }

    fun summary(ctx: Context, flagged: Int, scanned: Int, errors: Int) {
        if (!canPost(ctx)) return
        val text = when {
            flagged > 0 -> "$flagged of $scanned files need your eyes"
            else -> "$scanned files checked — nothing flagged"
        } + if (errors > 0) " · $errors couldn't be read" else ""
        val b = NotificationCompat.Builder(ctx, CH_FLAGS)
            .setSmallIcon(R.drawable.ic_stat_flag)
            .setContentTitle(if (flagged > 0) "Scan done — $flagged flagged" else "Scan done")
            .setContentText(text)
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, null))
            .setColor(0xFF38F2FF.toInt())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicStub(ctx))
        runCatching { NotificationManagerCompat.from(ctx).notify(SUMMARY_ID, b.build()) }
    }
}
