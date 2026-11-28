package com.outbox.factcheck.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.outbox.factcheck.Graph
import com.outbox.factcheck.ScanState
import com.outbox.factcheck.analysis.Detectors
import com.outbox.factcheck.analysis.MediaAnalyzer
import com.outbox.factcheck.data.MediaRecord
import com.outbox.factcheck.data.Status
import com.outbox.factcheck.storage.Doc
import com.outbox.factcheck.storage.SafStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object {
        const val KEY_RESCAN_ALL = "rescanAll"
    }

    private data class Job(val doc: Doc, val parent: Doc, val isVideo: Boolean)

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(Notifier.PROGRESS_ID, Notifier.progress(applicationContext, "Fact Check", "Getting ready…", 0f), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val ctx = applicationContext
        val prefs = Graph.settings.prefs.value
        val repo = Graph.repo
        val storage = Graph.storage
        val rescanAll = inputData.getBoolean(KEY_RESCAN_ALL, false)

        runCatching { setForeground(getForegroundInfo()) }
        Graph.scan.value = ScanState(running = true, phase = "Finding photos and videos…", startedAt = System.currentTimeMillis())

        // 1. Inventory
        val jobs = mutableListOf<Job>()
        var lostFolders = 0
        for (folder in prefs.folders) {
            val tree = Uri.parse(folder)
            if (storage.root(tree) == null) {
                lostFolders++
                repo.log("FOLDER_UNREACHABLE", folder, null, null, "Access was revoked or the folder was removed — re-add it")
                continue
            }
            storage.walkMedia(tree) { doc, parent ->
                val prev = repo.get(doc.uri.toString())
                val skip = !rescanAll && prev != null && prev.status != Status.ERROR && prev.size == doc.size
                if (!skip) jobs += Job(doc, parent, SafStorage.isVideo(doc.name, doc.mime))
            }
            Graph.scan.value = Graph.scan.value.copy(phase = "Found ${jobs.size} new files…")
        }
        // Photos first (fast feedback), then videos shortest-first.
        jobs.sortWith(compareBy<Job> { it.isVideo }.thenBy { it.doc.size })

        repo.log("SCAN_START", "${jobs.size} files", prefs.sensitivity.label, if (prefs.deepVideo) "deep video" else "standard video")
        if (jobs.isEmpty()) {
            Graph.scan.value = ScanState(lastFinishedAt = System.currentTimeMillis(), lastSummary = if (lostFolders > 0) "Lost access to $lostFolders folder(s) — remove and re-add them" else "Nothing new to check")
            return@withContext Result.success()
        }

        var flagged = 0; var cleared = 0; var errors = 0
        val det = Detectors()
        val analyzer = MediaAnalyzer(ctx, det, repo.hitsDir)
        try {
            for ((i, job) in jobs.withIndex()) {
                if (isStopped) break
                val doc = job.doc
                Graph.scan.value = Graph.scan.value.copy(
                    running = true, phase = "Examining", currentName = doc.name, currentPass = if (job.isVideo) "Opening video" else "Full battery",
                    fileFraction = 0f, index = i + 1, total = jobs.size, flagged = flagged, cleared = cleared, errors = errors
                )
                val overall = i.toFloat() / jobs.size
                runCatching { setForeground(ForegroundInfo(Notifier.PROGRESS_ID, Notifier.progress(ctx, "Checking ${i + 1} of ${jobs.size} · $flagged flagged", doc.name, overall), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)) }
                setProgress(workDataOf("i" to i + 1, "n" to jobs.size, "flagged" to flagged))

                val base = MediaRecord(
                    id = doc.uri.toString(), treeUri = doc.treeUri.toString(), docId = doc.docId, parentDocId = job.parent.docId,
                    name = doc.name, mime = doc.mime, size = doc.size, lastModified = doc.lastModified, isVideo = job.isVideo,
                    status = Status.CLEARED, sensitivity = prefs.sensitivity.label
                )
                try {
                    val out = analyzer.analyze(doc.uri, job.isVideo, base.id, prefs.sensitivity, prefs.deepVideo) { p ->
                        // Old previews are left to the garbage collector: the screen may still be drawing them.
                        Graph.scan.value = Graph.scan.value.copy(fileFraction = p.fraction, currentPass = p.pass, preview = p.preview ?: Graph.scan.value.preview)
                    }
                    val prev = repo.get(base.id)
                    val ruledOut = prev?.dismissed == true
                    val isFlag = out.score >= prefs.sensitivity.threshold
                    // Cleared files keep no snapshots — this app exists to save space, not eat it.
                    if (!isFlag) out.hits.forEach { java.io.File(it.imagePath).delete() }
                    prev?.hits?.forEach { old -> if (out.hits.none { it.imagePath == old.imagePath }) java.io.File(old.imagePath).delete() }
                    var rec = base.copy(
                        status = if (isFlag) Status.FLAGGED else Status.CLEARED,
                        starred = prev?.starred == true, dismissed = ruledOut,
                        score = out.score, reasons = out.reasons, hits = if (isFlag) out.hits else emptyList(),
                        durationMs = out.durationMs, framesExamined = out.framesExamined, passes = out.passes,
                        takenAt = out.takenAt, location = out.location, device = out.device, scannedAt = System.currentTimeMillis()
                    )
                    repo.upsert(rec)
                    if (isFlag && ruledOut) {
                        cleared++
                        repo.log("STILL_RULED_OUT", doc.name, out.score.toString(), null, "Signals found again, but you ruled this one out before")
                    } else if (isFlag) {
                        flagged++
                        repo.log("FLAGGED", doc.name, out.score.toString(), null, out.reasons.take(3).joinToString(" | ") { it.text })
                        if (prefs.autoMove) {
                            ReviewActions.sendToReview(rec)
                            rec = repo.get(rec.id) ?: rec
                        }
                        if (prefs.notifyEach) Notifier.flagged(ctx, rec)
                    } else {
                        cleared++
                        repo.log("CLEARED", doc.name, out.score.toString(), null, "${out.framesExamined} frames · ${out.passes.size} passes")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    errors++
                    val msg = if (e is OutOfMemoryError) "Too large to process in memory" else (e.message ?: e::class.simpleName ?: "Unknown error")
                    repo.upsert(base.copy(status = Status.ERROR, error = msg))
                    repo.log("ERROR", doc.name, null, null, msg)
                }
            }
        } finally {
            det.close()
            repo.flush()
            val summary = "$flagged flagged · $cleared cleared" + (if (errors > 0) " · $errors unreadable" else "") +
                if (lostFolders > 0) " · lost access to $lostFolders folder(s)" else ""
            repo.log("SCAN_END", summary)
            Graph.scan.value = ScanState(lastFinishedAt = System.currentTimeMillis(), lastSummary = summary, flagged = flagged, cleared = cleared, errors = errors)
            Notifier.summary(ctx, flagged, flagged + cleared + errors, errors)
        }
        Result.success()
    }
}
