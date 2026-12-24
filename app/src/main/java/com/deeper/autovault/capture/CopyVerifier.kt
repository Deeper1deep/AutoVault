package com.deeper.autovault.capture

import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.data.toHex
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Encrypts, then decrypts what reached the disk and compares it with what was read. */
object CopyVerifier {
    fun encryptAndVerify(
        cipher: ChunkedCipher,
        input: InputStream,
        file: File,
        context: String,
        onChunk: () -> Unit,
    ): Verified {
        val read = MessageDigest.getInstance("SHA-256")
        val result = file.outputStream().use { sink ->
            cipher.encrypt(DigestInputStream(input, read), sink, context, onChunk).also { sink.fd.sync() }
        }
        val written = MessageDigest.getInstance("SHA-256")
        DigestOutputStream(Discard, written).use {
            cipher.decrypt(file, context, result.iv, ChunkedCipher.FORMAT_CURRENT, it, onChunk)
        }
        val digest = read.digest()
        if (!MessageDigest.isEqual(digest, written.digest())) {
            throw IOException("Encrypted copy does not match the original")
        }
        return Verified(result.iv, result.plainBytes, digest.toHex())
    }

    class Verified(val iv: ByteArray, val plainBytes: Long, val sha256: String)

    private object Discard : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }
}
