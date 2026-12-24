package com.deeper.autovault

import com.deeper.autovault.data.BackupMode
import com.deeper.autovault.data.BackupSelection
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSelectionTest {
    private val known = listOf("DCIM/Camera/", "Pictures/Screenshots/", "Download/")

    @Test
    fun presets() {
        assertTrue(BackupSelection().includes("Download/"))
        val camera = BackupSelection(BackupMode.CAMERA)
        assertTrue(camera.includes("DCIM/Camera/"))
        assertTrue(camera.includes("dcim/camera/burst"))
        assertFalse(camera.includes("DCIM/CameraRoll/"))
        assertFalse(camera.includes("Pictures/Screenshots/"))
    }

    @Test
    fun switchingOneFolderKeepsTheOthers() {
        val everything = BackupSelection().withFolder("Download/", false, known)
        assertFalse(everything.includes("Download/"))
        assertTrue(everything.includes("DCIM/Camera/"))
        assertTrue(everything.includes("New/Folder/"))

        val camera = BackupSelection(BackupMode.CAMERA).withFolder("Download/", true, known)
        assertTrue(camera.includes("Download/"))
        assertTrue(camera.includes("DCIM/Camera/"))
        assertFalse(camera.includes("Pictures/Screenshots/"))
        assertFalse(camera.includes("New/Folder/"))
    }

    @Test
    fun changingTheNewFolderDefaultDoesNotFlipKnownFolders() {
        val start = BackupSelection().withFolder("Download/", false, known)
        val changed = start.withIncludeNew(false, known)
        known.forEach { assertTrue(start.includes(it) == changed.includes(it)) }
        assertFalse(changed.includes("New/Folder/"))
    }
}
