package com.outbox.factcheck.storage

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Minimal storage operations, so the mover runs the same on SAF folders and in unit tests. */
interface FileOps<H> {
    fun name(handle: H): String
    fun mime(handle: H): String
    fun exists(handle: H): Boolean
    fun open(handle: H): InputStream
    /** Creates a new, empty file in [dir]. Providers may rename on collision; that's fine. */
    fun create(dir: H, name: String, mime: String): H?
    fun write(handle: H): OutputStream
    fun delete(handle: H): Boolean
}

/**
 * Moves a file without ever risking the only copy:
 *  1. Copy source → new file in destination, hashing the source bytes as they're read.
 *  2. Re-read the written copy from storage and hash it independently.
 *  3. Hashes differ → delete the bad copy, keep the original, report failure.
 *  4. Hashes match → only now delete the original.
 *  5. If the original can't be deleted, both copies stay and the result says so.
 */
class VerifiedMover<H>(private val ops: FileOps<H>) {

    sealed class Result<out H> {
        data class Moved<H>(val target: H, val sha256: String, val bytes: Long) : Result<H>()
        data class CopiedOriginalKept<H>(val target: H, val sha256: String, val reason: String) : Result<H>()
        data class Failed(val reason: String) : Result<Nothing>()
    }

    fun move(source: H, destDir: H): Result<H> {
        if (!ops.exists(source)) return Result.Failed("Original not found")
        val target = try {
            ops.create(destDir, ops.name(source), ops.mime(source))
        } catch (e: Exception) {
            null
        } ?: return Result.Failed("Couldn't create a copy in the Review folder")

        return try {
            val (sourceHash, bytes) = copyHashing(ops.open(source), ops.write(target))
            val copyHash = hash(ops.open(target))
            if (sourceHash != copyHash) {
                ops.delete(target)
                Result.Failed("Copy didn't match the original (hash mismatch) — original kept")
            } else if (ops.delete(source)) {
                Result.Moved(target, sourceHash, bytes)
            } else {
                Result.CopiedOriginalKept(target, sourceHash, "Verified copy made, but the original couldn't be removed")
            }
        } catch (e: Exception) {
            runCatching { ops.delete(target) }
            Result.Failed("Copy failed (${e.message ?: e::class.simpleName}) — original kept")
        }
    }

    private fun copyHashing(input: InputStream, output: OutputStream): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        input.use { inp ->
            output.use { out ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    digest.update(buf, 0, n)
                    out.write(buf, 0, n)
                    total += n
                }
                out.flush()
            }
        }
        return hex(digest.digest()) to total
    }

    companion object {
        fun hash(input: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            input.use { inp ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return hex(digest.digest())
        }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
