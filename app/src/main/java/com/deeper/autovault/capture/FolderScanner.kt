package com.deeper.autovault.capture

import android.content.Context
import android.provider.MediaStore
import com.deeper.autovault.data.BackupSelection
import com.deeper.autovault.data.CopyRules
import com.deeper.autovault.data.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GalleryFolder(val path: String, val name: String, val count: Int)

object FolderScanner {
    suspend fun scan(context: Context): List<GalleryFolder> = withContext(Dispatchers.IO) {
        val folders = LinkedHashMap<String, GalleryFolder>()
        val columns = arrayOf(
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        )
        MediaKind.entries.filter { MediaAccess.canRead(context, it) }.forEach { kind ->
            context.contentResolver.query(MediaStoreSource.collection(kind), columns, null, null, null)?.use {
                while (it.moveToNext()) {
                    val path = it.getString(0).orEmpty()
                    if (CopyRules.isOwnRestore(path)) continue
                    val key = BackupSelection.key(path)
                    val known = folders[key]
                    val name = it.getString(1) ?: path.trim('/').substringAfterLast('/').ifEmpty { "/" }
                    folders[key] = known?.copy(count = known.count + 1) ?: GalleryFolder(path, name, 1)
                }
            }
        }
        folders.values.sortedWith(compareByDescending<GalleryFolder> { it.count }.thenBy { it.name.lowercase() })
    }
}
