package com.deeper.autovault.crypto

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Written by a newer app. The file is fine and must be left alone. */
class UnsupportedFormatException(version: Int) : IOException("Unknown vault file format $version")

class TruncatedFileException : IOException("Encrypted file is truncated")

/**
 * AES-256-GCM in independent chunks, so large videos never have to fit in memory.
 *
 * Android Keystore holds back all GCM plaintext until the tag is verified, which means a
 * single-message file would need as much RAM as the video itself. Each chunk is therefore
 * its own GCM message: `[12-byte IV][ciphertext + 16-byte tag]`. The IV of the first chunk
 * is the file's IV and is also stored in the database record.
 *
 * Each file has a format version, kept in its database record and, from version 2, bound
 * into the authenticated data. Version 1 (every file written before versions existed) has
 * the same layout. A future layout takes a new number; readers must keep the old ones.
 *
 * The additional authenticated data binds every chunk to its file name, its position and
 * whether it is the last one, so chunks cannot be swapped, reordered or cut off unnoticed.
 */
class ChunkedCipher(
    private val chunkSize: Int = DEFAULT_CHUNK_SIZE,
    private val keyProvider: () -> SecretKey,
) {
    class Result(val iv: ByteArray, val plainBytes: Long)

    fun encrypt(
        input: InputStream,
        output: OutputStream,
        context: String,
        onChunk: () -> Unit = {},
        formatVersion: Int = FORMAT_CURRENT,
    ): Result {
        var current = ByteArray(chunkSize)
        var next = ByteArray(chunkSize)
        var currentLength = readFully(input, current)
        var index = 0L
        var total = 0L
        var firstIv: ByteArray? = null
        while (true) {
            onChunk()
            val nextLength = if (currentLength == chunkSize) readFully(input, next) else 0
            val last = nextLength == 0

            val cipher = Cipher.getInstance(TRANSFORMATION)
            // No IV is passed in: the key provider generates a fresh random one every time.
            cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
            val iv = cipher.iv
            check(iv.size == IV_BYTES) { "Unexpected IV length ${iv.size}" }
            cipher.updateAAD(aad(formatVersion, context, index, last))
            val encrypted = cipher.doFinal(current, 0, currentLength)
            output.write(iv)
            output.write(encrypted)

            if (firstIv == null) firstIv = iv
            total += currentLength
            if (last) break

            val swap = current
            current = next
            next = swap
            currentLength = nextLength
            index++
        }
        output.flush()
        return Result(checkNotNull(firstIv), total)
    }

    fun decrypt(
        file: File,
        context: String,
        expectedIv: ByteArray?,
        formatVersion: Int,
        output: OutputStream,
        onChunk: () -> Unit = {},
    ) {
        open(file, context, expectedIv, formatVersion).use { reader ->
            for (index in 0 until reader.chunkCount) {
                onChunk()
                output.write(reader.chunk(index))
            }
        }
        output.flush()
    }

    /** Random access to the plaintext without ever writing it to disk. */
    fun open(file: File, context: String, expectedIv: ByteArray?, formatVersion: Int): Reader =
        Reader(file, context, expectedIv, formatVersion)

    inner class Reader internal constructor(
        file: File,
        private val context: String,
        private val expectedIv: ByteArray?,
        private val formatVersion: Int,
    ) : Closeable {
        private val raf = RandomAccessFile(file, "r")
        private val sealedChunk = (chunkSize + OVERHEAD).toLong()
        private val length = raf.length()

        val chunkCount: Long = (length + sealedChunk - 1) / sealedChunk
        val size: Long = length - chunkCount * OVERHEAD

        private var cachedIndex = -1L
        private var cached = ByteArray(0)

        init {
            if (formatVersion !in FORMAT_LEGACY..FORMAT_CURRENT) {
                raf.close()
                throw UnsupportedFormatException(formatVersion)
            }
            if (chunkCount == 0L || length - (chunkCount - 1) * sealedChunk < OVERHEAD) {
                raf.close()
                throw TruncatedFileException()
            }
        }

        fun chunk(index: Long): ByteArray {
            if (index == cachedIndex) return cached
            val start = index * sealedChunk
            val sealed = ByteArray(minOf(sealedChunk, length - start).toInt())
            raf.seek(start)
            raf.readFully(sealed)
            val iv = sealed.copyOfRange(0, IV_BYTES)
            if (index == 0L && expectedIv != null && !iv.contentEquals(expectedIv)) {
                throw IOException("File does not match its record")
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(aad(formatVersion, context, index, index == chunkCount - 1))
            cached = cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
            cachedIndex = index
            return cached
        }

        /** The IV stored at the start of the file. */
        fun firstIv(): ByteArray {
            raf.seek(0)
            return ByteArray(IV_BYTES).also { raf.readFully(it) }
        }

        /** Returns the number of bytes copied, or -1 at the end of the data. */
        fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
            if (position >= size) return -1
            if (count == 0) return 0
            val data = chunk(position / chunkSize)
            val inChunk = (position % chunkSize).toInt()
            val copied = minOf(count, data.size - inChunk)
            System.arraycopy(data, inChunk, buffer, offset, copied)
            return copied
        }

        override fun close() = raf.close()
    }

    private fun aad(formatVersion: Int, context: String, index: Long, last: Boolean): ByteArray {
        val name = context.toByteArray(Charsets.UTF_8)
        // Version 1 had no prefix and must stay byte for byte as it was.
        val prefix = if (formatVersion == FORMAT_LEGACY) {
            ByteArray(0)
        } else {
            "AVF".toByteArray(Charsets.US_ASCII) + formatVersion.toByte()
        }
        return ByteBuffer.allocate(prefix.size + name.size + 9)
            .put(prefix)
            .put(name)
            .putLong(index)
            .put(if (last) 1.toByte() else 0.toByte())
            .array()
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var filled = 0
        while (filled < buffer.size) {
            val read = input.read(buffer, filled, buffer.size - filled)
            if (read < 0) break
            filled += read
        }
        return filled
    }

    companion object {
        const val FORMAT_LEGACY = 1
        const val FORMAT_CURRENT = 2
        const val DEFAULT_CHUNK_SIZE = 1 shl 20
        const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val OVERHEAD = IV_BYTES + TAG_BITS / 8
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
