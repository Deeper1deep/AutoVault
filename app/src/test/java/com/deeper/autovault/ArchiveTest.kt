package com.deeper.autovault

import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.transfer.ArchiveEntry
import com.deeper.autovault.transfer.ArchiveFormat
import com.deeper.autovault.transfer.ArchiveInputStream
import com.deeper.autovault.transfer.ArchiveOutputStream
import com.deeper.autovault.transfer.BoundedInputStream
import com.deeper.autovault.transfer.NotABackupException
import com.deeper.autovault.transfer.WrongPasswordException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

class ArchiveTest {
    private val password = "correct horse".toCharArray()
    private val media = ByteArray(2_500_000) { (it * 7).toByte() } // spans several frames
    private val entry = ArchiveEntry(
        MediaKind.VIDEO, "فيديو.mp4", "video/mp4", "DCIM/Camera/", 2_500_000, 2, 3, 4, 5, 2_500_000,
    )

    private fun archive(finish: Boolean = true): ByteArray {
        val bytes = ByteArrayOutputStream()
        val sealed = ArchiveOutputStream(bytes, password, iterations = 1_000)
        val out = DataOutputStream(sealed)
        ArchiveFormat.writeSummary(out, ArchiveFormat.Summary(1, media.size.toLong()))
        ArchiveFormat.writeEntry(out, entry)
        out.write(media)
        ArchiveFormat.writeEnd(out)
        if (finish) sealed.finish()
        return bytes.toByteArray()
    }

    private fun readAll(bytes: ByteArray, secret: CharArray = password) {
        val input = DataInputStream(ArchiveInputStream(ByteArrayInputStream(bytes), secret))
        ArchiveFormat.readSummary(input)
        while (true) {
            val next = ArchiveFormat.readEntry(input) ?: break
            BoundedInputStream(input, next.size).readBytes()
        }
    }

    @Test
    fun roundTrip() {
        val input = DataInputStream(ArchiveInputStream(ByteArrayInputStream(archive()), password))
        assertEquals(1, ArchiveFormat.readSummary(input).count)
        assertEquals(entry, ArchiveFormat.readEntry(input))
        assertArrayEquals(media, BoundedInputStream(input, entry.size).readBytes())
        assertNull(ArchiveFormat.readEntry(input))
    }

    @Test
    fun wrongPasswordAndForeignFilesAreReported() {
        assertThrows(WrongPasswordException::class.java) { readAll(archive(), "wrong password".toCharArray()) }
        assertThrows(NotABackupException::class.java) { readAll(ByteArray(100) { 1 }) }
    }

    @Test
    fun truncationAndEditsAreRejected() {
        val good = archive()
        assertThrows(IOException::class.java) { readAll(good.copyOf(good.size - 10)) }
        assertThrows(IOException::class.java) { readAll(archive(finish = false)) }
        val edited = good.copyOf().also { it[it.size - 100] = (it[it.size - 100] + 1).toByte() }
        assertThrows(IOException::class.java) { readAll(edited) }
    }
}
