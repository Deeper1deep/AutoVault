package com.deeper.autovault

import com.deeper.autovault.capture.CopyVerifier
import com.deeper.autovault.crypto.ChunkedCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.crypto.KeyGenerator

class CopyVerifierTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = ChunkedCipher(chunkSize = 64) { key }
    private val plain = ByteArray(500) { (it * 7).toByte() }

    private fun temporary() = File.createTempFile("vault", ".tmp").apply { deleteOnExit() }

    @Test
    fun aVerifiedCopyOpensToTheOriginal() {
        val file = temporary()
        val result = CopyVerifier.encryptAndVerify(cipher, plain.inputStream(), file, "name") {}
        val out = ByteArrayOutputStream()
        cipher.decrypt(file, "name", result.iv, ChunkedCipher.FORMAT_CURRENT, out)
        assertEquals(plain.size.toLong(), result.plainBytes)
        assertArrayEquals(plain, out.toByteArray())
    }

    @Test(expected = Exception::class)
    fun damageBeforeVerificationIsCaught() {
        val file = temporary()
        var chunks = 0
        // Flips a byte of the first chunk once everything has been written.
        CopyVerifier.encryptAndVerify(cipher, plain.inputStream(), file, "name") {
            if (++chunks == 9) {
                val bytes = file.readBytes()
                if (bytes.size < 40) throw IOException("unexpected")
                bytes[30] = (bytes[30].toInt() xor 1).toByte()
                file.writeBytes(bytes)
            }
        }
    }
}
