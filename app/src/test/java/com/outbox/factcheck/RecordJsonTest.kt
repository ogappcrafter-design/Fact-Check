package com.outbox.factcheck

import com.outbox.factcheck.analysis.Reason
import com.outbox.factcheck.analysis.Severity
import com.outbox.factcheck.data.Hit
import com.outbox.factcheck.data.MediaRecord
import com.outbox.factcheck.data.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordJsonTest {
    @Test fun roundTrip() {
        val r = MediaRecord(
            id = "content://x/tree/1/document/2", treeUri = "content://x/tree/1", docId = "2", parentDocId = "1",
            name = "VID_20261101.mp4", mime = "video/mp4", size = 123456789, lastModified = 1700000000000, isVideo = true,
            durationMs = 61000, status = Status.FLAGGED, score = 72,
            reasons = listOf(Reason("touching", "Faces touching", 35, Severity.STRONG, 12300), Reason("labels", "Scene", 8, Severity.WEAK)),
            hits = listOf(Hit("/data/hit.jpg", 12300, 70, "Faces touching")),
            framesExamined = 400, passes = listOf("Skim", "Sweep"), reviewDocId = "9", sha256 = "abc",
            starred = true, takenAt = 1700000000000, location = "39.6, -84.2"
        )
        val back = MediaRecord.fromJson(r.toJson())
        assertEquals(r, back.copy(scannedAt = r.scannedAt))
    }

    @Test fun missingOptionalFieldsAreTolerated() {
        val o = org.json.JSONObject().apply {
            put("id", "a"); put("treeUri", "t"); put("docId", "d"); put("name", "n"); put("status", "BOGUS")
        }
        val r = MediaRecord.fromJson(o)
        assertEquals(Status.ERROR, r.status)
        assertEquals(null, r.reviewDocId)
    }
}
