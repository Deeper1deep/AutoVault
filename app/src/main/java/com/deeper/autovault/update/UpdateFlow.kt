package com.deeper.autovault.update

import android.content.pm.PackageInstaller
import java.io.File

enum class UpdatePhase {
    IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, DOWNLOADED,
    INSTALL_BLOCKED, INSTALLING, INSTALL_CANCELLED, INSTALL_FAILED,
    CHECK_FAILED, DOWNLOAD_FAILED,
}

enum class InstallFailure {
    FILE_MISSING, UNREADABLE, SIGNATURE, NOT_NEWER, NO_INSTALLER,
    BLOCKED, CONFLICT, INCOMPATIBLE, INVALID, STORAGE, TIMEOUT, OTHER,
}

enum class UpdateAction { CHECK, DOWNLOAD, INSTALL, NONE }

/** Null when the downloaded APK may be handed to the installer. */
fun preflight(
    installedCode: Long,
    installedSigners: Set<String>,
    apkCode: Long,
    apkSigners: Set<String>,
): InstallFailure? = when {
    installedSigners.isEmpty() || apkSigners.isEmpty() -> InstallFailure.UNREADABLE
    installedSigners != apkSigners -> InstallFailure.SIGNATURE
    apkCode <= installedCode -> InstallFailure.NOT_NEWER
    else -> null
}

data class UpdateState(

    val phase: UpdatePhase = UpdatePhase.IDLE,
    val available: Release? = null,
    /** Newest version GitHub has named, even when it is the installed one. */
    val latest: String? = null,
    /** Time of the last successful check, 0 if there was none. */
    val lastChecked: Long = 0,
    /** 0..1 while downloading, otherwise null. */
    val progress: Float? = null,
    val downloaded: File? = null,
    val failure: InstallFailure? = null,
    val errorCode: Int? = null,
    /** The old ACTION_VIEW route was used, so no result will arrive. */
    val usedViewer: Boolean = false,
) {
    val action: UpdateAction
        get() = when {
            phase == UpdatePhase.CHECKING || phase == UpdatePhase.DOWNLOADING -> UpdateAction.NONE
            downloaded != null -> UpdateAction.INSTALL
            available != null -> UpdateAction.DOWNLOAD
            else -> UpdateAction.CHECK
        }

    private val busy get() = phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.INSTALLING

    private fun to(next: UpdatePhase) =
        copy(phase = next, progress = null, failure = null, errorCode = null, usedViewer = false)

    fun checking() = if (busy) this else to(UpdatePhase.CHECKING)

    fun checked(release: Release?, newest: String?, at: Long): UpdateState {
        if (busy) return copy(latest = newest, lastChecked = at)
        if (release == null) return UpdateState(UpdatePhase.UP_TO_DATE, latest = newest, lastChecked = at)

        val same = release == available
        val file = downloaded.takeIf { same }
        val keep = same && phase in setOf(
            UpdatePhase.INSTALL_BLOCKED, UpdatePhase.INSTALL_CANCELLED, UpdatePhase.INSTALL_FAILED,
        )
        val base = if (keep) this else to(if (file != null) UpdatePhase.DOWNLOADED else UpdatePhase.AVAILABLE)
        return base.copy(available = release, latest = newest, lastChecked = at, downloaded = file)
    }

    /** [previous] is the phase before the check; a quiet automatic failure returns to it. */
    fun checkFailed(previous: UpdatePhase, manual: Boolean) = when {
        busy -> this
        manual -> to(UpdatePhase.CHECK_FAILED)
        phase == UpdatePhase.CHECKING -> to(previous)
        else -> this
    }

    /** A release and file remembered from an earlier run. */
    fun restored(release: Release, file: File?): UpdateState {
        val fresh = phase == UpdatePhase.IDLE || phase == UpdatePhase.UP_TO_DATE
        val next = when {
            !fresh -> phase
            file != null -> UpdatePhase.DOWNLOADED
            else -> UpdatePhase.AVAILABLE
        }
        return copy(phase = next, available = release, downloaded = file)
    }

    fun downloading() = to(UpdatePhase.DOWNLOADING).copy(progress = 0f, downloaded = null)

    fun downloadFinished(file: File) = to(UpdatePhase.DOWNLOADED).copy(downloaded = file)


    fun downloadFailed() = to(UpdatePhase.DOWNLOAD_FAILED)

    fun blocked() = to(UpdatePhase.INSTALL_BLOCKED)

    fun installing(viewer: Boolean = false) = to(UpdatePhase.INSTALLING).copy(usedViewer = viewer)

    fun installFailed(reason: InstallFailure, code: Int? = null): UpdateState {
        val unusable = reason == InstallFailure.FILE_MISSING || reason == InstallFailure.UNREADABLE
        return to(UpdatePhase.INSTALL_FAILED)
            .copy(failure = reason, errorCode = code, downloaded = downloaded.takeUnless { unusable })
    }

    /** A final PackageInstaller status. */
    fun installResult(status: Int): UpdateState = when (status) {
        PackageInstaller.STATUS_SUCCESS ->
            UpdateState(UpdatePhase.UP_TO_DATE, latest = latest, lastChecked = lastChecked)
        PackageInstaller.STATUS_FAILURE_ABORTED -> to(UpdatePhase.INSTALL_CANCELLED)
        else -> installFailed(
            when (status) {
                PackageInstaller.STATUS_FAILURE_BLOCKED -> InstallFailure.BLOCKED
                PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallFailure.CONFLICT
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> InstallFailure.INCOMPATIBLE
                PackageInstaller.STATUS_FAILURE_INVALID -> InstallFailure.INVALID
                PackageInstaller.STATUS_FAILURE_STORAGE -> InstallFailure.STORAGE
                PackageInstaller.STATUS_FAILURE_TIMEOUT -> InstallFailure.TIMEOUT
                else -> InstallFailure.OTHER
            },
            status,
        )
    }
}
