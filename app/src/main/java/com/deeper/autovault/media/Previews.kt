package com.deeper.autovault.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.util.LruCache
import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downscaled previews. Full-size plaintext only ever exists in memory, and the thumbnails
 * cached on disk are encrypted like the copies themselves.
 */
class Previews(context: Context, private val repository: VaultRepository) {
    private val directory = File(context.cacheDir, "thumbs")
    private val limit = Semaphore(2)

    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    fun cached(item: VaultItem): Bitmap? = memory.get(item.fileName)

    suspend fun thumbnail(item: VaultItem): Bitmap? = cached(item) ?: withContext(Dispatchers.IO) {
        limit.withPermit {
            (attempt { readDisk(item) } ?: attempt { decode(item, THUMBNAIL_PIXELS)?.also { writeDisk(item, it) } })
                ?.also { memory.put(item.fileName, it) }
        }
    }

    suspend fun full(item: VaultItem): Bitmap? = withContext(Dispatchers.IO) {
        attempt { decode(item, PREVIEW_PIXELS) }
    }

    /** False if the encrypted file of this copy is no longer there. */
    fun isAvailable(item: VaultItem): Boolean = repository.file(item).exists()

    fun remove(item: VaultItem) {
        memory.remove(item.fileName)
        File(directory, item.fileName).delete()
    }

    private fun decode(item: VaultItem, maxPixels: Int): Bitmap? =
        if (item.kind == MediaKind.IMAGE) decodeImage(item, maxPixels) else decodeFrame(item, maxPixels)

    private fun decodeImage(item: VaultItem, maxPixels: Int): Bitmap {
        val bytes = ByteArrayOutputStream(item.sizeBytes.toInt()).also {
            repository.cipher.decrypt(repository.file(item), item.fileName, item.iv, item.formatVersion, it)
        }.toByteArray()
        // ImageDecoder also applies the EXIF rotation.
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = max(info.size.width, info.size.height)
            if (largest > maxPixels) {
                val scale = maxPixels.toFloat() / largest
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }

    private fun decodeFrame(item: VaultItem, maxPixels: Int): Bitmap? =
        EncryptedMediaDataSource(repository.open(item)).use { source ->
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(source)
                retriever.getScaledFrameAtTime(
                    0,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxPixels,
                    maxPixels,
                )
            } finally {
                retriever.release()
            }
        }

    private fun readDisk(item: VaultItem): Bitmap? {
        val file = File(directory, item.fileName)
        if (!file.exists()) return null
        val output = ByteArrayOutputStream()
        repository.cipher.decrypt(file, thumbContext(item), null, ChunkedCipher.FORMAT_CURRENT, output)
        val bytes = output.toByteArray()
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun writeDisk(item: VaultItem, bitmap: Bitmap) {
        directory.mkdirs()
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        File(directory, item.fileName).outputStream().use {
            repository.cipher.encrypt(jpeg.toByteArray().inputStream(), it, thumbContext(item))
        }
    }

    private fun thumbContext(item: VaultItem) = "thumb:${item.fileName}"

    /** A damaged or huge file must show a placeholder, not crash the app. */
    private inline fun <T> attempt(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private companion object {
        const val THUMBNAIL_PIXELS = 320
        const val PREVIEW_PIXELS = 2560
    }
}
