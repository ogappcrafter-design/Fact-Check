package com.outbox.factcheck.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.outbox.factcheck.Graph
import com.outbox.factcheck.analysis.Sensitivity
import com.outbox.factcheck.data.MediaRecord
import com.outbox.factcheck.data.Prefs
import com.outbox.factcheck.data.Status
import com.outbox.factcheck.work.ReviewActions
import com.outbox.factcheck.work.ScanScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Stats(val flagged: Int, val important: Int, val cleared: Int, val errors: Int, val reviewBytes: Long, val scanned: Int)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val prefs: StateFlow<Prefs> = Graph.settings.prefs
    val scan = Graph.scan
    val records: StateFlow<Map<String, MediaRecord>> = Graph.repo.records

    val stats: StateFlow<Stats> = records.map { m ->
        val v = m.values
        Stats(
            flagged = v.count { it.status == Status.FLAGGED && !it.dismissed },
            important = v.count { it.starred && !it.dismissed },
            cleared = v.count { it.status == Status.CLEARED },
            errors = v.count { it.status == Status.ERROR },
            reviewBytes = v.filter { it.inReview }.sumOf { it.size },
            scanned = v.size
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Stats(0, 0, 0, 0, 0, 0))

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast = _toast.asSharedFlow()

    fun addFolder(uri: Uri) {
        val cr = getApplication<Application>().contentResolver
        runCatching { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { _toast.tryEmit("Couldn't get permanent access to that folder"); return }
        Graph.settings.edit { it.copy(folders = (it.folders + uri.toString()).distinct()) }
        _toast.tryEmit("Folder added")
    }

    fun removeFolder(uri: String) {
        runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        Graph.settings.edit { it.copy(folders = it.folders - uri) }
    }

    fun folderLabel(uri: String): String =
        Uri.decode(uri).substringAfterLast("/tree/").substringAfter(":").ifBlank { "Storage" }.let { if (it.length > 34) "…" + it.takeLast(33) else it }

    fun setSensitivity(s: Sensitivity) = Graph.settings.edit { it.copy(sensitivity = s) }
    fun edit(change: (Prefs) -> Prefs) {
        val before = prefs.value
        Graph.settings.edit(change)
        if (before.nightly != prefs.value.nightly) ScanScheduler.setNightly(getApplication(), prefs.value.nightly)
    }
    fun finishOnboarding() = Graph.settings.edit { it.copy(onboarded = true) }

    fun startScan(rescanAll: Boolean = false) {
        if (prefs.value.folders.isEmpty()) { _toast.tryEmit("Add a folder first"); return }
        Graph.scan.value = Graph.scan.value.copy(running = true, phase = if (prefs.value.chargingOnly) "Waiting for charger…" else "Starting…", startedAt = System.currentTimeMillis())
        ScanScheduler.scanNow(getApplication(), rescanAll, prefs.value.chargingOnly)
    }

    fun stopScan() {
        ScanScheduler.stop(getApplication())
        Graph.scan.value = Graph.scan.value.copy(running = false, phase = "Stopping…")
        _toast.tryEmit("Scan stopped — progress so far is saved")
    }

    private fun act(block: () -> ReviewActions.Outcome) {
        viewModelScope.launch(Dispatchers.IO) {
            when (val o = block()) {
                is ReviewActions.Outcome.Ok -> _toast.emit(o.message)
                is ReviewActions.Outcome.Err -> _toast.emit(o.message)
            }
        }
    }

    fun sendToReview(r: MediaRecord) = act { ReviewActions.sendToReview(r) }
    fun restore(r: MediaRecord) = act { ReviewActions.restore(r) }
    fun star(r: MediaRecord) = viewModelScope.launch(Dispatchers.IO) { ReviewActions.star(r, !r.starred) }

    fun clearHistory() = viewModelScope.launch(Dispatchers.IO) {
        Graph.repo.clearHistory()
        _toast.emit("History cleared. Files in Review were kept.")
    }

    fun logLines(): List<String> = Graph.repo.logLines()
}
