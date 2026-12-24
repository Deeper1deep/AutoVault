package com.deeper.autovault

import java.io.File
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.SecretKey

/**
 * Writes a file the way the builds before format versions did, independently of the app's
 * own code: `[IV][ciphertext + tag]` per chunk, with name, index and last flag as AAD.
 */
object LegacyFile {
    fun write(file: File, key: SecretKey, name: String, plain: ByteArray, chunkSize: Int = 1 shl 20): ByteArray {
        val chunks = maxOf(1, (plain.size + chunkSize - 1) / chunkSize)
        var first = ByteArray(0)
        file.outputStream().use { out ->
            for (index in 0 until chunks) {
                val from = index * chunkSize
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val bytes = name.toByteArray()
                cipher.updateAAD(
                    ByteBuffer.allocate(bytes.size + 9).put(bytes).putLong(index.toLong())
                        .put(if (index == chunks - 1) 1.toByte() else 0.toByte()).array(),
                )
                out.write(cipher.iv)
                out.write(cipher.doFinal(plain, from, minOf(chunkSize, plain.size - from)))
                if (index == 0) first = cipher.iv
            }
        }
        return first
    }
}
