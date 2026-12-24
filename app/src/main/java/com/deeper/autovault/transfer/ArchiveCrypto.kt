package com.deeper.autovault.transfer

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * `.avbackup` container. It depends only on the password, never on a device key.
 *
 *   header : "AVBK" | version 1 | PBKDF2 iterations (int) | salt (16) | base IV (12)
 *   frames : final flag (1) | sealed length (int) | AES-256-GCM ciphertext + tag
 *
 * Each frame's IV is the base IV xor the frame number. The header, frame number and final
 * flag are authenticated, so edits, reordering and truncation are all detected.
 */

class WrongPasswordException : IOException("Wrong password or damaged file")

class NotABackupException : IOException("Not an AutoVault backup")

private val MAGIC = byteArrayOf('A'.code.toByte(), 'V'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
private const val VERSION = 1
private const val CHUNK = 1 shl 20
private const val TAG_BYTES = 16
private const val MAX_ITERATIONS = 5_000_000
private const val HEADER_BYTES = 4 + 1 + 4 + 16 + 12

private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
    val spec = PBEKeySpec(password, salt, iterations, 256)
    return try {
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        SecretKeySpec(bytes, "AES")
    } finally {
        spec.clearPassword()
    }
}

private fun frameCipher(
    mode: Int,
    key: SecretKey,
    header: ByteArray,
    baseIv: ByteArray,
    frame: Long,
    last: Boolean,
): Cipher {
    val iv = baseIv.copyOf()
    for (i in 0 until 8) iv[iv.size - 1 - i] = (iv[iv.size - 1 - i].toInt() xor (frame ushr (8 * i)).toInt()).toByte()
    return Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(TAG_BYTES * 8, iv))
        updateAAD(header)
        updateAAD(ByteBuffer.allocate(9).putLong(frame).put(if (last) 1.toByte() else 0.toByte()).array())
    }
}

/** Call [finish] only when everything was written; an unfinished archive is rejected. */
class ArchiveOutputStream(
    target: OutputStream,
    password: CharArray,
    iterations: Int = DEFAULT_ITERATIONS,
) : OutputStream() {
    private val out = DataOutputStream(target)
    private val buffer = ByteArray(CHUNK)
    private var filled = 0
    private var frame = 0L
    private val baseIv = ByteArray(12)
    private val header: ByteArray
    private val key: SecretKey

    init {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        random.nextBytes(baseIv)
        header = ByteBuffer.allocate(HEADER_BYTES)
            .put(MAGIC).put(VERSION.toByte()).putInt(iterations).put(salt).put(baseIv)
            .array()
        key = deriveKey(password, salt, iterations)
        out.write(header)
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        var from = offset
        var left = length
        while (left > 0) {
            if (filled == CHUNK) emit(last = false)
            val count = minOf(left, CHUNK - filled)
            System.arraycopy(bytes, from, buffer, filled, count)
            filled += count
            from += count
            left -= count
        }
    }

    fun finish() {
        emit(last = true)
        out.flush()
    }

    private fun emit(last: Boolean) {
        val sealed = frameCipher(Cipher.ENCRYPT_MODE, key, header, baseIv, frame, last)
            .doFinal(buffer, 0, filled)
        out.writeByte(if (last) 1 else 0)
        out.writeInt(sealed.size)
        out.write(sealed)
        frame++
        filled = 0
    }

    companion object {
        const val DEFAULT_ITERATIONS = 600_000
    }
}

/** The constructor verifies the password by opening the first frame. */
class ArchiveInputStream(source: InputStream, password: CharArray) : InputStream() {
    private val input = DataInputStream(source)
    private val header = ByteArray(HEADER_BYTES)
    private val baseIv: ByteArray
    private val key: SecretKey
    private var data = ByteArray(0)
    private var position = 0
    private var frame = 0L
    private var ended = false

    init {
        try {
            input.readFully(header)
        } catch (e: EOFException) {
            throw NotABackupException()
        }
        val fields = ByteBuffer.wrap(header)
        val magic = ByteArray(4).also { fields.get(it) }
        if (!magic.contentEquals(MAGIC) || fields.get().toInt() != VERSION) throw NotABackupException()
        val iterations = fields.getInt()
        if (iterations !in 1..MAX_ITERATIONS) throw NotABackupException()
        val salt = ByteArray(16).also { fields.get(it) }
        baseIv = ByteArray(12).also { fields.get(it) }
        key = deriveKey(password, salt, iterations)
        fill()
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (position == data.size) {
            if (ended) return -1
            fill()
        }
        val count = minOf(length, data.size - position)
        System.arraycopy(data, position, bytes, offset, count)
        position += count
        return count
    }

    private fun fill() {
        val last: Boolean
        val sealed: ByteArray
        try {
            last = input.readUnsignedByte() == 1
            val length = input.readInt()
            if (length < TAG_BYTES || length > CHUNK + TAG_BYTES) throw IOException("Damaged backup")
            sealed = ByteArray(length).also { input.readFully(it) }
        } catch (e: EOFException) {
            throw IOException("Backup is incomplete")
        }
        data = try {
            frameCipher(Cipher.DECRYPT_MODE, key, header, baseIv, frame, last).doFinal(sealed)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        }
        position = 0
        frame++
        ended = last
    }
}
