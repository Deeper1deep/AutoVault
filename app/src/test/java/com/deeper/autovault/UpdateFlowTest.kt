package com.deeper.autovault

import android.content.pm.PackageInstaller
import com.deeper.autovault.update.InstallFailure
import com.deeper.autovault.update.Release
import com.deeper.autovault.update.UpdateAction
import com.deeper.autovault.update.UpdatePhase
import com.deeper.autovault.update.UpdateState
import com.deeper.autovault.update.preflight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class UpdateFlowTest {
    private val release = Release("v1.2.2", "", "url", "a.apk", 1, null)
    private val file = File("a.apk")
    private val ready = UpdateState().checked(release, "v1.2.2", 10).downloading().downloadFinished(file)

    @Test
    fun preflightChecksSignatureThenVersion() {
        assertNull(preflight(4, setOf("a"), 5, setOf("a")))
        assertEquals(InstallFailure.SIGNATURE, preflight(4, setOf("a"), 5, setOf("b")))
        assertEquals(InstallFailure.NOT_NEWER, preflight(5, setOf("a"), 5, setOf("a")))
        assertEquals(InstallFailure.UNREADABLE, preflight(4, setOf("a"), 5, emptySet()))
    }

    @Test
    fun actionFollowsTheState() {
        assertEquals(UpdateAction.CHECK, UpdateState().action)
        assertEquals(UpdateAction.NONE, UpdateState().checking().action)
        assertEquals(UpdateAction.DOWNLOAD, UpdateState().checked(release, "v1.2.2", 10).action)

        assertEquals(UpdateAction.INSTALL, ready.action)
    }

    @Test
    fun blockedKeepsTheDownload() {
        val after = ready.blocked().checked(release, "v1.2.2", 20)
        assertEquals(UpdatePhase.INSTALL_BLOCKED, after.phase)
        assertEquals(file, after.downloaded)
    }

    @Test
    fun installResultsAreShown() {
        val cancelled = ready.installing().installResult(PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(UpdatePhase.INSTALL_CANCELLED, cancelled.phase)
        val full = ready.installing().installResult(PackageInstaller.STATUS_FAILURE_STORAGE)
        assertEquals(InstallFailure.STORAGE, full.failure)
        assertEquals(PackageInstaller.STATUS_FAILURE_STORAGE, full.errorCode)
    }

    @Test
    fun failedChecksDoNotCountAsChecked() {
        val manual = UpdateState().checking().checkFailed(UpdatePhase.IDLE, manual = true)
        assertEquals(UpdatePhase.CHECK_FAILED, manual.phase)
        assertEquals(0L, manual.lastChecked)
        val quiet = UpdateState().checking().checkFailed(UpdatePhase.IDLE, manual = false)
        assertEquals(UpdatePhase.IDLE, quiet.phase)
    }

    @Test
    fun aCheckDoesNotInterruptADownload() {
        val running = UpdateState().checked(release, "v1.2.2", 10).downloading()
        assertEquals(UpdatePhase.DOWNLOADING, running.checked(null, "v1.2.2", 20).phase)

    }
}
