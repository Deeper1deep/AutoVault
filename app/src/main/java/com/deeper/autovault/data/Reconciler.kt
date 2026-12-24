package com.deeper.autovault.data

import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.crypto.TruncatedFileException
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import javax.crypto.AEADBadTagException

/**
 * Settles whatever an interrupted operation left behind. It must only run while nothing is
 * being written and while the vault key exists.
 *
 * A file is deleted only when it is proven unreadable. Any other error leaves it in place
 * for the next start.
 */
class Reconciler(
    private val database: VaultDatabase,
    private val cipher: ChunkedCipher,
    private val directory: File,
) {
    private sealed interface Check {
        class Readable(
            val iv: ByteArray,
            val size: Long,
            val header: ByteArray,
            val sha256: String,
            val formatVersion: Int,
        ) : Check

        /** Truncated or failing authentication: no key will ever open it. */
        data object Broken : Check

        /** Could not tell this time. */
        data object Unknown : Check
    }

    suspend fun run() {
        directory.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
        val dao = database.dao()
        for (item in dao.unfinished()) {
            val file = File(directory, item.fileName)
            if (item.state == ItemState.DELETING || !file.exists()) {
                file.delete()
                dao.delete(item.id)
                continue
            }
            when (val check = check(file, item.formatVersion)) {
                is Check.Readable -> {
                    dao.markHandled(HandledEntry(item.kind, item.mediaStoreId, item.mediaStoreSize, item.dateModified))
                    dao.complete(item.id, check.iv, check.size, check.sha256)
                }
                Check.Broken -> {
                    file.delete()
                    dao.delete(item.id)
                }
                Check.Unknown -> Unit
            }
        }
        recoverOrphans()
    }

    /** Files with no record at all, from an older build or a lost database. */
    private suspend fun recoverOrphans() {
        val files = directory.listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".tmp") }
        val dao = database.dao()
        val known = dao.fileNames().toHashSet()
        for (file in files) {
            if (file.name in known) continue
            when (val check = checkAnyVersion(file)) {
                is Check.Readable -> dao.insert(recovered(file, check))
                Check.Broken -> file.delete()
                Check.Unknown -> Unit
            }
        }
    }

    private fun recovered(file: File, check: Check.Readable): VaultItem {
        val type = MediaSniffer.sniff(check.header)
        val modified = file.lastModified()
        return VaultItem(
            kind = type.kind,
            displayName = "recovered_${file.name.take(8)}.${type.extension}",
            mimeType = type.mimeType,
            sizeBytes = check.size,
            mediaStoreSize = check.size,
            dateModified = modified / 1000,
            dateTaken = modified,
            relativePath = "",
            mediaStoreId = -1,
            fileName = file.name,
            iv = check.iv,
            createdAt = modified,
            contentHash = check.sha256,
            formatVersion = check.formatVersion,
        )
    }

    /** Without a record the version is found by trying; broken only if no version opens it. */
    private fun checkAnyVersion(file: File): Check {
        var result: Check = Check.Broken
        for (version in ChunkedCipher.FORMAT_CURRENT downTo ChunkedCipher.FORMAT_LEGACY) {
            when (val check = check(file, version)) {
                is Check.Readable -> return check
                Check.Unknown -> result = Check.Unknown
                Check.Broken -> Unit
            }
        }
        return result
    }

    /** Decrypts the whole file, keeping nothing but its size and first bytes. */
    private fun check(file: File, formatVersion: Int): Check = try {
        val header = Header()
        val iv = cipher.open(file, file.name, null, formatVersion).use { reader ->
            for (index in 0 until reader.chunkCount) header.write(reader.chunk(index))
            reader.firstIv()
        }
        Check.Readable(iv, header.total, header.bytes(), header.sha256(), formatVersion)
    } catch (e: AEADBadTagException) {
        Check.Broken
    } catch (e: TruncatedFileException) {
        Check.Broken
    } catch (e: GeneralSecurityException) {
        Check.Unknown
    } catch (e: IOException) {
        Check.Unknown
    } catch (e: RuntimeException) {
        Check.Unknown
    }

    private class Header : OutputStream() {
        private val first = ByteArray(MediaSniffer.HEADER_BYTES)
        var total = 0L
            private set

        private val digest = MessageDigest.getInstance("SHA-256")

        fun sha256() = digest.digest().toHex()

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (total < first.size) {
                System.arraycopy(b, off, first, total.toInt(), minOf(len.toLong(), first.size - total).toInt())
            }
            digest.update(b, off, len)
            total += len
        }

        fun bytes() = first.copyOf(minOf(total, first.size.toLong()).toInt())
    }
}
