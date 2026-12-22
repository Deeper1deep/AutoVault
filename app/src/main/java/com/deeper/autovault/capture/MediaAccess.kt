package com.deeper.autovault.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.deeper.autovault.data.MediaKind

enum class AccessLevel { NONE, PARTIAL, ONE_TYPE, FULL }

object MediaAccess {
    fun requestPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** True only with access to the whole collection, not just hand-picked items. */
    fun canRead(context: Context, kind: MediaKind): Boolean {
        val permission = when {
            Build.VERSION.SDK_INT < 33 -> Manifest.permission.READ_EXTERNAL_STORAGE
            kind == MediaKind.IMAGE -> Manifest.permission.READ_MEDIA_IMAGES
            else -> Manifest.permission.READ_MEDIA_VIDEO
        }
        return granted(context, permission)
    }

    fun level(context: Context): AccessLevel {
        val images = canRead(context, MediaKind.IMAGE)
        val videos = canRead(context, MediaKind.VIDEO)
        return when {
            images && videos -> AccessLevel.FULL
            images || videos -> AccessLevel.ONE_TYPE
            Build.VERSION.SDK_INT >= 34 &&
                granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> AccessLevel.PARTIAL
            else -> AccessLevel.NONE
        }
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)

    private fun granted(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
