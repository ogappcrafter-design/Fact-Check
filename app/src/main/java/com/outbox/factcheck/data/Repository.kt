package com.outbox.factcheck.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Scan results live in a single JSON file, written atomically (temp file + rename)
 * so a crash mid-save can never corrupt the history.
 */
class Repository(context: Context) {
    private val dir = File(context.filesDir, "factcheck").apply { mkdirs() }
    private val stateFile = File(dir, "records.json")
    private val logFile = File(dir, "evidence-log.tsv")
    val hitsDir = File(dir, "hits").apply { mkdirs() }

    private val lock = Any()
    private val _records = MutableStateFlow<Map<String, MediaRecord>>(emptyMap())
    val records: StateFlow<Map<String, MediaRecord>> = _records.asStateFlow()

    init { load() }

    private fun load() {
        val loaded = runCatching {
            if (!stateFile.exists()) emptyMap() else {
                val arr = JSONArray(stateFile.readText())
                (0 until arr.length()).map { MediaRecord.fromJson(arr.getJSONObject(it)) }.associateBy { it.id }
            }
        }.getOrElse {
            // Keep the unreadable file for inspection instead of silently losing it.
            stateFile.renameTo(File(dir, "records.corrupt.${System.currentTimeMillis()}.json"))
            emptyMap()
        }
        _records.value = loaded
    }

    private fun persist(map: Map<String, MediaRecord>) {
        val tmp = File(dir, "records.json.tmp")
        tmp.writeText(JSONArray(map.values.map { it.toJson() }).toString())
        if (!tmp.renameTo(stateFile)) {
            stateFile.delete(); tmp.renameTo(stateFile)
        }
    }

    private var lastPersist = 0L
    private var dirty = false

    /** Scans call this per file; disk writes are batched (max every 4s) so huge folders stay fast. */
    fun upsert(record: MediaRecord) = synchronized(lock) {
        val next = _records.value + (record.id to record)
        _records.value = next
        dirty = true
        val now = System.currentTimeMillis()
        if (now - lastPersist > 4000) { persist(next); lastPersist = now; dirty = false }
    }

    fun flush() = synchronized(lock) {
        if (dirty) { persist(_records.value); lastPersist = System.currentTimeMillis(); dirty = false }
    }

    fun update(id: String, change: (MediaRecord) -> MediaRecord) = synchronized(lock) {
        val cur = _records.value[id] ?: return@synchronized
        val next = _records.value + (id to change(cur))
        persist(next)
        _records.value = next
    }

    fun get(id: String) = _records.value[id]

    /** A file that moved (e.g. restored from Review) gets a new address; keep its history under the new key. */
    fun rekey(oldId: String, record: MediaRecord) = synchronized(lock) {
        val next = _records.value - oldId + (record.id to record)
        persist(next)
        _records.value = next
    }

    /** Forget scan history (files themselves are never touched). Records still in Review are kept. */
    fun clearHistory(keepInReview: Boolean = true) = synchronized(lock) {
        val keep = if (keepInReview) _records.value.filterValues { it.inReview } else emptyMap()
        val keepImages = keep.values.flatMap { r -> r.hits.map { it.imagePath } }.toSet()
        hitsDir.listFiles()?.forEach { if (it.absolutePath !in keepImages) it.delete() }
        persist(keep)
        _records.value = keep
    }

    fun log(action: String, vararg fields: String?) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        val line = (listOf(ts, action) + fields.map { (it ?: "").replace('\t', ' ').replace('\n', ' ') }).joinToString("\t")
        synchronized(lock) { logFile.appendText(line + "\n") }
    }

    fun logLines(): List<String> = if (logFile.exists()) logFile.readLines().asReversed() else emptyList()
    fun logFile(): File = logFile
}
