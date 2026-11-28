package com.outbox.factcheck.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/** A document inside a folder tree the user granted us. */
data class Doc(
    val treeUri: Uri,
    val docId: String,
    val name: String,
    val mime: String,
    val size: Long = 0,
    val lastModified: Long = 0
) {
    val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
}

class SafStorage(private val context: Context) : FileOps<Doc> {
    private val cr: ContentResolver get() = context.contentResolver

    companion object {
        const val REVIEW_DIR = "Fact Check - Review"
        private val MEDIA_EXT = Regex(".*\\.(jpe?g|png|webp|heic|heif|gif|bmp|dng|mp4|3gp|mkv|webm|mov|m4v|avi)$", RegexOption.IGNORE_CASE)

        fun isMedia(name: String, mime: String) =
            mime.startsWith("image/") || mime.startsWith("video/") || MEDIA_EXT.matches(name)

        fun isVideo(name: String, mime: String) =
            mime.startsWith("video/") || Regex(".*\\.(mp4|3gp|mkv|webm|mov|m4v|avi)$", RegexOption.IGNORE_CASE).matches(name)
    }

    fun root(treeUri: Uri): Doc? {
        val id = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        return query(treeUri, id)
    }

    fun query(treeUri: Uri, docId: String): Doc? {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return runCatching {
            cr.query(uri, PROJ, null, null, null)?.use { c ->
                if (c.moveToFirst()) Doc(treeUri, c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getLong(4)) else null
            }
        }.getOrNull()
    }

    fun children(dir: Doc): List<Doc> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(dir.treeUri, dir.docId)
        val out = mutableListOf<Doc>()
        runCatching {
            cr.query(uri, PROJ, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    out += Doc(dir.treeUri, c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getLong(4))
                }
            }
        }
        return out
    }

    /** All media under [treeUri], recursively, skipping our own Review folder and hidden folders. */
    fun walkMedia(treeUri: Uri, onFound: (file: Doc, parent: Doc) -> Unit) {
        val root = root(treeUri) ?: return
        val stack = ArrayDeque<Doc>()
        stack += root
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            for (child in children(dir)) {
                if (child.mime == Document.MIME_TYPE_DIR) {
                    if (child.name != REVIEW_DIR && !child.name.startsWith(".")) stack += child
                } else if (isMedia(child.name, child.mime) && !child.name.startsWith(".")) {
                    onFound(child, dir)
                }
            }
        }
    }

    /** Review folder at the top of the picked tree, hidden from the gallery with .nomedia. */
    private val reviewCache = java.util.concurrent.ConcurrentHashMap<String, Doc>()

    fun reviewDir(treeUri: Uri): Doc? {
        reviewCache[treeUri.toString()]?.let { cached -> if (query(treeUri, cached.docId) != null) return cached }
        val root = root(treeUri) ?: return null
        val existing = children(root).firstOrNull { it.mime == Document.MIME_TYPE_DIR && it.name == REVIEW_DIR }
        val dir = existing ?: runCatching {
            DocumentsContract.createDocument(cr, root.uri, Document.MIME_TYPE_DIR, REVIEW_DIR)
        }.getOrNull()?.let { query(treeUri, DocumentsContract.getDocumentId(it)) } ?: return null
        if (children(dir).none { it.name == ".nomedia" }) {
            runCatching { DocumentsContract.createDocument(cr, dir.uri, "application/octet-stream", ".nomedia") }
        }
        reviewCache[treeUri.toString()] = dir
        return dir
    }

    override fun name(handle: Doc) = handle.name
    override fun mime(handle: Doc) = handle.mime.ifBlank { "application/octet-stream" }
    override fun exists(handle: Doc) = query(handle.treeUri, handle.docId) != null
    override fun open(handle: Doc): InputStream =
        cr.openInputStream(handle.uri) ?: throw FileNotFoundException(handle.name)

    override fun create(dir: Doc, name: String, mime: String): Doc? {
        val created = DocumentsContract.createDocument(cr, dir.uri, mime, name) ?: return null
        return query(dir.treeUri, DocumentsContract.getDocumentId(created))
            ?: Doc(dir.treeUri, DocumentsContract.getDocumentId(created), name, mime)
    }

    override fun write(handle: Doc): OutputStream =
        cr.openOutputStream(handle.uri, "wt") ?: throw FileNotFoundException(handle.name)

    override fun delete(handle: Doc): Boolean =
        runCatching { DocumentsContract.deleteDocument(cr, handle.uri) }.getOrDefault(false)

    private val PROJ = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED
    )
}
