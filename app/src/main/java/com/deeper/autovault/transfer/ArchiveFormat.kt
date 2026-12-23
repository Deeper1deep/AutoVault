package com.deeper.autovault.transfer

import com.deeper.autovault.data.MediaKind
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** Everything needed to recreate one vault item on any phone. */
data class ArchiveEntry(
    val kind: MediaKind,
    val displayName: String,
    val mimeType: String,
    val relativePath: String,
    val mediaStoreSize: Long,
    val dateModified: Long,
    val dateTaken: Long,
    val mediaStoreId: Long,
    val createdAt: Long,
    val size: Long,
)

/** Plaintext layout inside the encrypted container: a summary, then entry + bytes pairs. */
object ArchiveFormat {
    data class Summary(val count: Int, val totalBytes: Long)

    fun writeSummary(out: DataOutputStream, summary: Summary) {
        out.writeInt(summary.count)
        out.writeLong(summary.totalBytes)
    }

    fun readSummary(input: DataInputStream) = Summary(input.readInt(), input.readLong())

    fun writeEntry(out: DataOutputStream, entry: ArchiveEntry) {
        out.writeBoolean(true)
        out.writeUTF(entry.kind.name)
        out.writeUTF(entry.displayName)
        out.writeUTF(entry.mimeType)
        out.writeUTF(entry.relativePath)
        out.writeLong(entry.mediaStoreSize)
        out.writeLong(entry.dateModified)
        out.writeLong(entry.dateTaken)
        out.writeLong(entry.mediaStoreId)
        out.writeLong(entry.createdAt)
        out.writeLong(entry.size)
    }

    fun writeEnd(out: DataOutputStream) = out.writeBoolean(false)

    /** Returns null after the last entry. The caller must then consume exactly `size` bytes. */
    fun readEntry(input: DataInputStream): ArchiveEntry? {
        if (!input.readBoolean()) return null
        val kindName = input.readUTF()
        val kind = MediaKind.entries.firstOrNull { it.name == kindName } ?: throw IOException("Unknown item type")
        val entry = ArchiveEntry(
            kind = kind,
            displayName = input.readUTF().replace('/', '_').replace('\\', '_'),
            mimeType = input.readUTF(),
            relativePath = input.readUTF(),
            mediaStoreSize = input.readLong(),
            dateModified = input.readLong(),
            dateTaken = input.readLong(),
            mediaStoreId = input.readLong(),
            createdAt = input.readLong(),
            size = input.readLong(),
        )
        if (entry.size < 0) throw IOException("Damaged backup")
        return entry
    }
}

/** Exactly [length] bytes of the source; ending early is an error, not a short file. */
class BoundedInputStream(private val source: InputStream, length: Long) : InputStream() {
    private var left = length

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (left == 0L) return -1
        if (length == 0) return 0
        val count = source.read(bytes, offset, minOf(length.toLong(), left).toInt())
        if (count < 0) throw EOFException("Backup is incomplete")
        left -= count
        return count
    }
}
