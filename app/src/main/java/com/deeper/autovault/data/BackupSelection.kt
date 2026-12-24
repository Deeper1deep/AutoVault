package com.deeper.autovault.data

enum class BackupMode { EVERYTHING, CAMERA, CUSTOM }

/**
 * Which gallery folders are copied. In custom mode [includeNew] is the default for every
 * folder and [exceptions] are the folders switched the other way, so folders that appear
 * later behave predictably.
 */
data class BackupSelection(
    val mode: BackupMode = BackupMode.EVERYTHING,
    val includeNew: Boolean = true,
    val exceptions: Set<String> = emptySet(),
) {
    fun includes(relativePath: String): Boolean {
        val key = key(relativePath)
        return when (mode) {
            BackupMode.EVERYTHING -> true
            BackupMode.CAMERA -> key.startsWith(CAMERA)
            BackupMode.CUSTOM -> includeNew != (key in exceptions)
        }
    }

    /** The same choices expressed as custom mode, so one switch can be changed. */
    fun toCustom(knownPaths: Collection<String>): BackupSelection = when (mode) {
        BackupMode.CUSTOM -> this
        BackupMode.EVERYTHING -> BackupSelection(BackupMode.CUSTOM, includeNew = true)
        BackupMode.CAMERA -> BackupSelection(
            BackupMode.CUSTOM,
            includeNew = false,
            exceptions = knownPaths.map(::key).filter { it.startsWith(CAMERA) }.toSet(),
        )
    }

    fun withFolder(relativePath: String, enabled: Boolean, knownPaths: Collection<String>): BackupSelection {
        val custom = toCustom(knownPaths)
        val key = key(relativePath)
        val changed = if (enabled != custom.includeNew) custom.exceptions + key else custom.exceptions - key
        return custom.copy(exceptions = changed)
    }

    /** Changes the default for future folders without flipping any folder shown now. */
    fun withIncludeNew(value: Boolean, knownPaths: Collection<String>): BackupSelection {
        val custom = toCustom(knownPaths)
        val exceptions = knownPaths.map(::key).filter { custom.includes(it) != value }.toSet()
        return custom.copy(includeNew = value, exceptions = exceptions)
    }

    companion object {
        private const val CAMERA = "dcim/camera/"

        fun key(relativePath: String): String = relativePath.trim('/').lowercase() + "/"
    }
}
