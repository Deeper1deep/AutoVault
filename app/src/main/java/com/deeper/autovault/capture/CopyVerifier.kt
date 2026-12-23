package com.deeper.autovault.capture

import com.deeper.autovault.crypto.ChunkedCipher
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
    ): ChunkedCipher.Result {
        val read = MessageDigest.getInstance("SHA-256")
        val result = file.outputStream().use { sink ->
            cipher.encrypt(DigestInputStream(input, read), sink, context, onChunk).also { sink.fd.sync() }
        }
        val written = MessageDigest.getInstance("SHA-256")
        DigestOutputStream(Discard, written).use {
            cipher.decrypt(file, context, result.iv, it, onChunk)
        }
        if (!MessageDigest.isEqual(read.digest(), written.digest())) {
            throw IOException("Encrypted copy does not match the original")
        }
        return result
    }

    private object Discard : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }
}
