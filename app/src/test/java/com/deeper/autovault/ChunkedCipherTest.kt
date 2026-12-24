package com.deeper.autovault

import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.crypto.UnsupportedFormatException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.KeyGenerator

/** Uses a software key; the app uses the same code with a Keystore key. */
class ChunkedCipherTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = ChunkedCipher(chunkSize = 64) { key }

    private fun sample(size: Int) = ByteArray(size) { (it * 31).toByte() }

    private fun seal(plain: ByteArray): Pair<File, ChunkedCipher.Result> {
        val file = File.createTempFile("vault", ".bin").apply { deleteOnExit() }
        val result = file.outputStream().use { cipher.encrypt(plain.inputStream(), it, "name") }
        return file to result
    }

    private fun open(
        file: File,
        iv: ByteArray?,
        context: String = "name",
        version: Int = ChunkedCipher.FORMAT_CURRENT,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        cipher.decrypt(file, context, iv, version, out)
        return out.toByteArray()
    }

    private fun fails(block: () -> Unit) = runCatching(block).isFailure

    @Test
    fun roundTripAroundChunkBoundaries() {
        for (size in listOf(0, 1, 63, 64, 65, 128, 1000)) {
            val plain = sample(size)
            val (file, result) = seal(plain)
            assertEquals(size.toLong(), result.plainBytes)
            assertEquals(ChunkedCipher.IV_BYTES, result.iv.size)
            assertArrayEquals(plain, open(file, result.iv))
        }
    }

    @Test
    fun everyFileGetsItsOwnIv() {
        assertFalse(seal(sample(10)).second.iv.contentEquals(seal(sample(10)).second.iv))
    }

    @Test
    fun randomAccessReadsTheRightBytes() {
        val plain = sample(500)
        val (file, result) = seal(plain)
        cipher.open(file, "name", result.iv, ChunkedCipher.FORMAT_CURRENT).use { reader ->
            assertEquals(500, reader.size)
            val buffer = ByteArray(10)
            assertEquals(4, reader.read(60, buffer, 0, 10)) // stops at the chunk edge
            assertArrayEquals(plain.copyOfRange(60, 64), buffer.copyOf(4))
            assertEquals(-1, reader.read(500, buffer, 0, 10))
        }
    }

    @Test
    fun tamperingIsDetected() {
        val (file, result) = seal(sample(200))
        assertTrue(fails { open(file, result.iv, context = "other") })

        val original = file.readBytes()
        file.writeBytes(original.copyOf(2 * (64 + 28))) // whole chunks cut off the end
        assertTrue(fails { open(file, result.iv) })

        file.writeBytes(original.also { it[20] = (it[20] + 1).toByte() })
        assertTrue(fails { open(file, result.iv) })
    }

    @Test
    fun filesWrittenBeforeVersionsStillOpen() {
        for (size in listOf(0, 10, 64, 200)) {
            val plain = sample(size)
            val file = File.createTempFile("legacy", ".bin").apply { deleteOnExit() }
            val iv = LegacyFile.write(file, key, "name", plain, chunkSize = 64)
            assertArrayEquals(plain, open(file, iv, version = ChunkedCipher.FORMAT_LEGACY))
        }
    }

    @Test(expected = Exception::class)
    fun theVersionIsAuthenticated() {
        val (file, result) = seal(sample(100))
        open(file, result.iv, version = ChunkedCipher.FORMAT_LEGACY)
    }

    @Test(expected = UnsupportedFormatException::class)
    fun aNewerFormatIsRefusedNotMisread() {
        val (file, result) = seal(sample(100))
        open(file, result.iv, version = ChunkedCipher.FORMAT_CURRENT + 1)
    }
}
