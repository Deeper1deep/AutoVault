package com.deeper.autovault.capture

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import com.deeper.autovault.data.MediaCandidate
import com.deeper.autovault.data.MediaKind

object MediaStoreSource {
    fun collection(kind: MediaKind): Uri = when (kind) {
        MediaKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }

    fun uri(kind: MediaKind, id: Long): Uri = ContentUris.withAppendedId(collection(kind), id)

    private val columns = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.IS_PENDING,
    )

    /** Items added since [floorSeconds], oldest first. Pending and trashed items are excluded by Android. */
    fun query(context: Context, kind: MediaKind, floorSeconds: Long): List<MediaCandidate> =
        read(
            context,
            kind,
            collection(kind),
            "${MediaStore.MediaColumns.DATE_ADDED} >= ?",
            arrayOf(floorSeconds.toString()),
        )

    /** The real length of the file right now, which MediaStore's size can lag behind. */
    fun fileLength(context: Context, item: MediaCandidate): Long =
        context.contentResolver.openFileDescriptor(uri(item.kind, item.id), "r")?.use { it.statSize } ?: -1

    fun isReadableVideo(context: Context, id: Long): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri(MediaKind.VIDEO, id))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) != null
        } catch (e: RuntimeException) {
            false
        } finally {
            retriever.release()
        }
    }

    fun reload(context: Context, kind: MediaKind, id: Long): MediaCandidate? =
        read(context, kind, uri(kind, id), null, null).firstOrNull()

    private fun read(
        context: Context,
        kind: MediaKind,
        uri: Uri,
        selection: String?,
        arguments: Array<String>?,
    ): List<MediaCandidate> {
        val order = "${MediaStore.MediaColumns.DATE_ADDED} ASC, ${MediaStore.MediaColumns._ID} ASC"
        val result = mutableListOf<MediaCandidate>()
        context.contentResolver.query(uri, columns, selection, arguments, order)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                result += MediaCandidate(
                    kind = kind,
                    id = id,
                    displayName = cursor.getString(1) ?: "media_$id",
                    mimeType = cursor.getString(2) ?: if (kind == MediaKind.IMAGE) "image/jpeg" else "video/mp4",
                    size = cursor.getLong(3),
                    dateAdded = cursor.getLong(4),
                    dateModified = cursor.getLong(5),
                    dateTaken = if (cursor.isNull(6)) null else cursor.getLong(6),
                    relativePath = cursor.getString(7).orEmpty(),
                    pending = cursor.getInt(8) == 1,
                )
            }
        }
        return result
    }
}
