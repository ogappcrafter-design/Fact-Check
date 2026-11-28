package com.outbox.factcheck

import com.outbox.factcheck.storage.FileOps
import com.outbox.factcheck.storage.VerifiedMover
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import kotlin.random.Random

/** java.io.File implementation of FileOps, with switches to simulate storage failures. */
class LocalOps : FileOps<File> {
    var corruptWrites = false
    var refuseDelete = false
    var failCreate = false
    var crashMidWrite = false

    override fun name(handle: File) = handle.name
    override fun mime(handle: File) = "application/octet-stream"
    override fun exists(handle: File) = handle.isFile
    override fun open(handle: File): InputStream = handle.inputStream()
    override fun create(dir: File, name: String, mime: String): File? {
        if (failCreate) return null
        var f = File(dir, name); var n = 1
        while (f.exists()) { f = File(dir, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}"); n++ }
        f.createNewFile(); return f
    }
    override fun write(handle: File): OutputStream {
        val base = handle.outputStream()
        return object : FilterOutputStream(base) {
            var written = 0
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (crashMidWrite && written > 1000) throw java.io.IOException("disk yanked")
                val copy = b.copyOfRange(off, off + len)
                if (corruptWrites && written == 0 && copy.isNotEmpty()) copy[0] = (copy[0] + 1).toByte()
                written += len
                out.write(copy)
            }
        }
    }
    override fun delete(handle: File) = if (refuseDelete) false else handle.delete()
}

class VerifiedMoverTest {
    private lateinit var root: File
    private lateinit var src: File
    private lateinit var review: File
    private val ops = LocalOps()
    private val mover = VerifiedMover(ops)

    @Before fun setUp() {
        root = Files.createTempDirectory("fc").toFile()
        src = File(root, "camera").apply { mkdirs() }
        review = File(root, "review").apply { mkdirs() }
    }

    @After fun tearDown() { root.deleteRecursively() }

    private fun file(name: String, bytes: ByteArray = Random(1).nextBytes(500_000)) = File(src, name).apply { writeBytes(bytes) }

    @Test fun movesAndVerifies() {
        val bytes = Random(5).nextBytes(1_234_567)
        val f = file("VID_1.mp4", bytes)
        val r = mover.move(f, review)
        assertTrue(r is VerifiedMover.Result.Moved)
        r as VerifiedMover.Result.Moved
        assertFalse(f.exists())
        assertArrayEquals(bytes, r.target.readBytes())
        assertEquals(bytes.size.toLong(), r.bytes)
        assertEquals(VerifiedMover.hash(r.target.inputStream()), r.sha256)
    }

    @Test fun corruptedCopyKeepsOriginalAndRemovesBadCopy() {
        ops.corruptWrites = true
        val f = file("IMG_2.jpg")
        val r = mover.move(f, review)
        assertTrue(r is VerifiedMover.Result.Failed)
        assertTrue(f.exists())
        assertEquals(0, review.listFiles()!!.size)
    }

    @Test fun crashMidCopyKeepsOriginal() {
        ops.crashMidWrite = true
        val f = file("IMG_3.jpg")
        val before = f.readBytes()
        val r = mover.move(f, review)
        assertTrue(r is VerifiedMover.Result.Failed)
        assertArrayEquals(before, f.readBytes())
        assertEquals(0, review.listFiles()!!.size)
    }

    @Test fun undeletableOriginalIsReportedNotHidden() {
        ops.refuseDelete = true
        val f = file("IMG_4.jpg")
        val r = mover.move(f, review)
        assertTrue(r is VerifiedMover.Result.CopiedOriginalKept)
        assertTrue(f.exists())
        assertEquals(1, review.listFiles()!!.size)
    }

    @Test fun cannotCreateTargetFailsSafely() {
        ops.failCreate = true
        val f = file("IMG_5.jpg")
        assertTrue(mover.move(f, review) is VerifiedMover.Result.Failed)
        assertTrue(f.exists())
    }

    @Test fun missingSourceFails() {
        assertTrue(mover.move(File(src, "ghost.jpg"), review) is VerifiedMover.Result.Failed)
    }

    @Test fun collisionsNeverOverwrite() {
        val a = file("IMG_6.jpg", byteArrayOf(1, 2, 3))
        mover.move(a, review)
        val b = file("IMG_6.jpg", byteArrayOf(4, 5, 6, 7))
        val r = mover.move(b, review) as VerifiedMover.Result.Moved
        assertEquals(2, review.listFiles()!!.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), File(review, "IMG_6.jpg").readBytes())
        assertArrayEquals(byteArrayOf(4, 5, 6, 7), r.target.readBytes())
    }

    @Test fun emptyFileMoves() {
        val f = file("empty.jpg", ByteArray(0))
        assertTrue(mover.move(f, review) is VerifiedMover.Result.Moved)
    }
}
