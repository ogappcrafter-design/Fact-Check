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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import com.outbox.factcheck.ScanState
import com.outbox.factcheck.work.ScanEngine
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
        _toast.tryEmit("Folder added. Counting photos and videos…")
        refreshFolders()
    }

    fun removeFolder(uri: String) {
        runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        Graph.settings.edit { it.copy(folders = it.folders - uri) }
        refreshFolders()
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

    private val _pickFolder = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val pickFolder = _pickFolder.asSharedFlow()

    /** Photo/video count per folder; -1 = no access, null = still counting. */
    private val _folderCounts = MutableStateFlow<Map<String, Int?>>(emptyMap())
    val folderCounts: StateFlow<Map<String, Int?>> = _folderCounts

    init { refreshFolders() }

    fun refreshFolders() {
        val folders = prefs.value.folders
        _folderCounts.value = folders.associateWith { _folderCounts.value[it] }
        viewModelScope.launch(Dispatchers.IO) {
            for (f in folders) {
                val tree = Uri.parse(f)
                val n = if (Graph.storage.root(tree) == null) -1 else {
                    var c = 0; Graph.storage.walkMedia(tree) { _, _ -> c++ }; c
                }
                _folderCounts.value = _folderCounts.value + (f to n)
            }
        }
    }

    fun startScan(rescanAll: Boolean = false) {
        val app = getApplication<Application>()
        val p = prefs.value
        if (p.folders.isEmpty()) {
            _toast.tryEmit("First, pick the folder that has your photos and videos")
            _pickFolder.tryEmit(Unit)
            return
        }
        if (ScanEngine.isBusy) { _toast.tryEmit("Already scanning"); return }
        Graph.scan.value = ScanState(
            running = true,
            phase = if (p.chargingOnly) "Waiting for the charger (turn this off in Settings)" else "Starting…",
            startedAt = System.currentTimeMillis()
        )
        ScanScheduler.scanNow(app, rescanAll, p.chargingOnly)
        if (p.chargingOnly) return
        // Watchdog: if Android hasn't started the background job in a few seconds, run it right here.
        viewModelScope.launch {
            delay(6000)
            if (!ScanEngine.isBusy && Graph.scan.value.running) {
                ScanScheduler.stop(app)
                Graph.inAppScan = Graph.appScope.launch {
                    ScanEngine.run(app, rescanAll, { !isActive }) { _, _, _ -> }
                    refreshFolders()
                }
                _toast.emit("Android held the background scan back, so it's running in the app. Keep Fact Check open.")
            }
        }
    }

    fun stopScan() {
        ScanScheduler.stop(getApplication())
        Graph.inAppScan?.cancel(); Graph.inAppScan = null
        if (!ScanEngine.isBusy) Graph.scan.value = ScanState(lastFinishedAt = System.currentTimeMillis(), lastSummary = "Stopped. Progress so far is saved.")
        else Graph.scan.value = Graph.scan.value.copy(phase = "Stopping…")
        _toast.tryEmit("Scan stopped. Progress so far is saved.")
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
