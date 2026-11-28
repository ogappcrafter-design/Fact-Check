package com.outbox.factcheck.data

import com.outbox.factcheck.analysis.Reason
import com.outbox.factcheck.analysis.Severity
import org.json.JSONArray
import org.json.JSONObject

enum class Status { FLAGGED, CLEARED, ERROR, RESTORED }

/** One saved frame that triggered a flag, with the overlay drawn on it. */
data class Hit(val imagePath: String, val timeMs: Long?, val score: Int, val summary: String)

data class MediaRecord(
    val id: String,              // stable key: original document URI
    val treeUri: String,
    val docId: String,
    val parentDocId: String,
    val name: String,
    val mime: String,
    val size: Long,
    val lastModified: Long,
    val isVideo: Boolean,
    val durationMs: Long = 0,
    val status: Status,
    val score: Int = 0,
    val reasons: List<Reason> = emptyList(),
    val hits: List<Hit> = emptyList(),
    val scannedAt: Long = System.currentTimeMillis(),
    val sensitivity: String = "",
    val framesExamined: Int = 0,
    val passes: List<String> = emptyList(),
    val reviewDocId: String? = null,   // set once safely moved into the Review folder
    val sha256: String? = null,
    val starred: Boolean = false,
    val dismissed: Boolean = false,
    val takenAt: Long? = null,
    val location: String? = null,
    val device: String? = null,
    val error: String? = null
) {
    val inReview get() = reviewDocId != null

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("treeUri", treeUri); put("docId", docId); put("parentDocId", parentDocId)
        put("name", name); put("mime", mime); put("size", size); put("lastModified", lastModified)
        put("isVideo", isVideo); put("durationMs", durationMs); put("status", status.name)
        put("score", score); put("scannedAt", scannedAt); put("sensitivity", sensitivity)
        put("framesExamined", framesExamined)
        put("passes", JSONArray(passes))
        put("reasons", JSONArray(reasons.map { r ->
            JSONObject().apply {
                put("code", r.code); put("text", r.text); put("points", r.points); put("severity", r.severity.name)
                r.timeMs?.let { put("timeMs", it) }
            }
        }))
        put("hits", JSONArray(hits.map { h ->
            JSONObject().apply {
                put("imagePath", h.imagePath); put("score", h.score); put("summary", h.summary)
                h.timeMs?.let { put("timeMs", it) }
            }
        }))
        reviewDocId?.let { put("reviewDocId", it) }
        sha256?.let { put("sha256", it) }
        put("starred", starred); put("dismissed", dismissed)
        takenAt?.let { put("takenAt", it) }
        location?.let { put("location", it) }
        device?.let { put("device", it) }
        error?.let { put("error", it) }
    }

    companion object {
        fun fromJson(o: JSONObject): MediaRecord {
            fun optLong(k: String): Long? = if (o.has(k) && !o.isNull(k)) o.getLong(k) else null
            fun optStr(k: String): String? = if (o.has(k) && !o.isNull(k)) o.getString(k) else null
            val reasons = o.optJSONArray("reasons")?.let { a ->
                (0 until a.length()).map { i ->
                    val r = a.getJSONObject(i)
                    Reason(
                        r.getString("code"), r.getString("text"), r.getInt("points"),
                        runCatching { Severity.valueOf(r.getString("severity")) }.getOrDefault(Severity.WEAK),
                        if (r.has("timeMs")) r.getLong("timeMs") else null
                    )
                }
            } ?: emptyList()
            val hits = o.optJSONArray("hits")?.let { a ->
                (0 until a.length()).map { i ->
                    val h = a.getJSONObject(i)
                    Hit(h.getString("imagePath"), if (h.has("timeMs")) h.getLong("timeMs") else null, h.optInt("score"), h.optString("summary"))
                }
            } ?: emptyList()
            val passes = o.optJSONArray("passes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            return MediaRecord(
                id = o.getString("id"), treeUri = o.getString("treeUri"), docId = o.getString("docId"),
                parentDocId = o.optString("parentDocId"), name = o.getString("name"), mime = o.optString("mime"),
                size = o.optLong("size"), lastModified = o.optLong("lastModified"), isVideo = o.optBoolean("isVideo"),
                durationMs = o.optLong("durationMs"),
                status = runCatching { Status.valueOf(o.getString("status")) }.getOrDefault(Status.ERROR),
                score = o.optInt("score"), reasons = reasons, hits = hits, scannedAt = o.optLong("scannedAt"),
                sensitivity = o.optString("sensitivity"), framesExamined = o.optInt("framesExamined"), passes = passes,
                reviewDocId = optStr("reviewDocId"), sha256 = optStr("sha256"),
                starred = o.optBoolean("starred"), dismissed = o.optBoolean("dismissed"),
                takenAt = optLong("takenAt"), location = optStr("location"), device = optStr("device"), error = optStr("error")
            )
        }
    }
}
