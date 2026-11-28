package com.outbox.factcheck.work

import android.net.Uri
import com.outbox.factcheck.Graph
import com.outbox.factcheck.data.MediaRecord
import com.outbox.factcheck.data.Status
import com.outbox.factcheck.storage.Doc
import com.outbox.factcheck.storage.VerifiedMover

/** Safe moves in and out of the Review folder. Every outcome goes in the evidence log. */
object ReviewActions {

    sealed class Outcome { data class Ok(val message: String) : Outcome(); data class Err(val message: String) : Outcome() }

    /** Where the file is right now (Review folder or original), without touching storage. */
    fun uriOf(r: MediaRecord): Uri =
        android.provider.DocumentsContract.buildDocumentUriUsingTree(Uri.parse(r.treeUri), r.reviewDocId ?: r.docId)

    fun currentDoc(r: MediaRecord): Doc {
        val tree = Uri.parse(r.treeUri)
        val id = r.reviewDocId ?: r.docId
        return Graph.storage.query(tree, id) ?: Doc(tree, id, r.name, r.mime)
    }

    fun sendToReview(r: MediaRecord): Outcome {
        if (r.inReview) return Outcome.Ok("Already in Review")
        val storage = Graph.storage
        val tree = Uri.parse(r.treeUri)
        val source = storage.query(tree, r.docId) ?: return Outcome.Err("Original not found — it may have been moved or deleted")
        val dir = storage.reviewDir(tree) ?: return Outcome.Err("Couldn't create the Review folder")
        return when (val res = VerifiedMover(storage).move(source, dir)) {
            is VerifiedMover.Result.Moved -> {
                Graph.repo.update(r.id) { it.copy(reviewDocId = res.target.docId, sha256 = res.sha256, status = Status.FLAGGED, dismissed = false) }
                Graph.repo.log("MOVED_TO_REVIEW", r.name, r.score.toString(), res.sha256, "${res.bytes} bytes")
                Outcome.Ok("Moved to Review (verified)")
            }
            is VerifiedMover.Result.CopiedOriginalKept -> {
                Graph.repo.update(r.id) { it.copy(reviewDocId = res.target.docId, sha256 = res.sha256, status = Status.FLAGGED) }
                Graph.repo.log("COPIED_ORIGINAL_KEPT", r.name, r.score.toString(), res.sha256, res.reason)
                Outcome.Ok("Copied to Review; original also kept")
            }
            is VerifiedMover.Result.Failed -> {
                Graph.repo.log("MOVE_FAILED", r.name, r.score.toString(), null, res.reason)
                Outcome.Err(res.reason)
            }
        }
    }

    /** "Not it" — put it back where it came from. */
    fun restore(r: MediaRecord): Outcome {
        val storage = Graph.storage
        val tree = Uri.parse(r.treeUri)
        val reviewId = r.reviewDocId ?: run {
            Graph.repo.update(r.id) { it.copy(status = Status.RESTORED, dismissed = true) }
            Graph.repo.log("DISMISSED", r.name, r.score.toString())
            return Outcome.Ok("Dismissed")
        }
        val inReview = storage.query(tree, reviewId) ?: return Outcome.Err("File isn't in the Review folder anymore")
        val parent = storage.query(tree, r.parentDocId) ?: storage.root(tree) ?: return Outcome.Err("Original folder not found")
        return when (val res = VerifiedMover(storage).move(inReview, parent)) {
            is VerifiedMover.Result.Moved -> {
                Graph.repo.rekey(r.id, r.copy(id = res.target.uri.toString(), docId = res.target.docId, parentDocId = parent.docId, reviewDocId = null, status = Status.RESTORED, dismissed = true))
                Graph.repo.log("RESTORED", r.name, r.score.toString(), res.sha256)
                Outcome.Ok("Moved back to its original folder")
            }
            is VerifiedMover.Result.CopiedOriginalKept -> {
                Graph.repo.rekey(r.id, r.copy(id = res.target.uri.toString(), docId = res.target.docId, parentDocId = parent.docId, reviewDocId = null, status = Status.RESTORED, dismissed = true))
                Graph.repo.log("RESTORED_COPY_KEPT", r.name, r.score.toString(), res.sha256, res.reason)
                Outcome.Ok("Copied back; Review copy also kept")
            }
            is VerifiedMover.Result.Failed -> {
                Graph.repo.log("RESTORE_FAILED", r.name, r.score.toString(), null, res.reason)
                Outcome.Err(res.reason)
            }
        }
    }

    fun star(r: MediaRecord, on: Boolean) {
        Graph.repo.update(r.id) { it.copy(starred = on) }
        Graph.repo.log(if (on) "MARKED_IMPORTANT" else "UNMARKED", r.name, r.score.toString(), r.sha256)
    }
}
