package com.deeper.autovault.data

import com.deeper.autovault.crypto.ChunkedCipher
import java.io.File
import java.security.MessageDigest

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

object ContentHash {
    /** SHA-256 of a copy's plaintext. Throws if the file cannot be decrypted. */
    fun of(cipher: ChunkedCipher, file: File, name: String, formatVersion: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
        cipher.open(file, name, null, formatVersion).use { reader ->
            for (index in 0 until reader.chunkCount) digest.update(reader.chunk(index))
        }
        return digest.digest().toHex()
    }
}
