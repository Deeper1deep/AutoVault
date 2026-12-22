package com.deeper.autovault.media

import android.media.MediaDataSource
import com.deeper.autovault.crypto.ChunkedCipher

/** Lets MediaMetadataRetriever read a video straight from the encrypted file. */
class EncryptedMediaDataSource(private val reader: ChunkedCipher.Reader) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
        synchronized(reader) { reader.read(position, buffer, offset, size) }

    override fun getSize(): Long = reader.size

    override fun close() = reader.close()
}
