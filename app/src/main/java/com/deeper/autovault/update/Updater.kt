package com.deeper.autovault.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.deeper.autovault.data.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

/** The only code in the app that opens a network connection. */
object Updater {
    private const val LATEST = "https://api.github.com/repos/Deeper1deep/AutoVault/releases/latest"
    private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    private val LAST_CHECK = longPreferencesKey("update_last_check")
    private val CACHED = stringPreferencesKey("update_release")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(UpdateState())
    val state = mutable.asStateFlow()

    private const val NO_SESSION = -1
    private const val REPLACING = -2
    private val checkRunning = AtomicBoolean()
    private val downloadRunning = AtomicBoolean()
    private val installPreparing = AtomicBoolean()

    @Volatile private var manualRequested = false
    @Volatile private var sessionId = NO_SESSION

    /** Shows the last known release and, at most once a day, asks GitHub again. */
    fun checkIfDue(context: Context, automatic: Boolean) {
        val app = context.applicationContext
        scope.launch {
            val prefs = app.dataStore.data.first()
            val cached = prefs[CACHED]?.let { parse(it) }
            val release = cached?.takeIf { isNewer(app, it) }

            val file = release?.takeIf { mutable.value.available == null }?.let { savedApk(app, it) }
            val last = prefs[LAST_CHECK] ?: 0
            mutable.update {
                val next = it.copy(latest = it.latest ?: cached?.version, lastChecked = maxOf(it.lastChecked, last))
                if (release != null && next.available == null) next.restored(release, file) else next
            }
            val since = System.currentTimeMillis() - last
            if (automatic && (since >= CHECK_INTERVAL_MS || since < 0)) check(app, manual = false)
        }
    }

    fun checkNow(context: Context) {
        val app = context.applicationContext
        scope.launch { check(app, manual = true) }
    }

    private suspend fun check(context: Context, manual: Boolean) {
        if (!checkRunning.compareAndSet(false, true)) {
            // A quiet check is already running: show it, and report its result.
            if (manual) {
                manualRequested = true
                mutable.update { it.checking() }
            }
            return
        }
        manualRequested = manual
        val previous = mutable.value.phase
        val quiet = previous == UpdatePhase.IDLE || previous == UpdatePhase.UP_TO_DATE ||
            previous == UpdatePhase.CHECK_FAILED
        if (manual || quiet) mutable.update { it.checking() }
        try {
            val json = fetch(LATEST)

            val release = json?.let { parse(it) ?: throw IOException("Unreadable release") }
            val newer = release?.takeIf { isNewer(context, it) }
            val now = System.currentTimeMillis()
            context.dataStore.edit {
                it[LAST_CHECK] = now
                if (json == null) it.remove(CACHED) else it[CACHED] = json
            }
            mutable.update { it.checked(newer, release?.version, now) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.update { it.checkFailed(previous, manualRequested) }
        } finally {
            checkRunning.set(false)
        }
    }

    fun download(context: Context) {
        val app = context.applicationContext
        val release = mutable.value.available ?: return checkNow(app)
        if (!downloadRunning.compareAndSet(false, true)) {
            mutable.update { it.copy(phase = UpdatePhase.DOWNLOADING) }
            return
        }
        mutable.update { it.downloading() }
        scope.launch {
            try {
                val file = fetchApk(app, release)
                mutable.update { it.downloadFinished(file) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {

                mutable.update { it.downloadFailed() }
            } finally {
                downloadRunning.set(false)
            }
        }
    }

    /**
     * Installs through a PackageInstaller session, or first opens the "install unknown apps"
     * switch. Android asks the user to confirm; nothing is installed silently.
     */
    fun install(activity: Context) {
        val app = activity.applicationContext
        val file = mutable.value.downloaded
        if (file == null || !file.exists()) {
            mutable.update { it.installFailed(InstallFailure.FILE_MISSING) }
            return
        }
        if (!activity.packageManager.canRequestPackageInstalls()) {
            mutable.update { it.blocked() }
            // If the phone has no such screen, the blocked message stays on show.
            runCatching {
                activity.startActivity(
                    Intent(
                        SystemSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}"),
                    ),
                )
            }
            return
        }
        mutable.update { it.installing() }

        if (!installPreparing.compareAndSet(false, true)) return
        scope.launch {
            try {
                val problem = inspect(app, file)
                if (problem != null) {
                    mutable.update { it.installFailed(problem) }
                } else {
                    commitSession(app, file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.installFailed(InstallFailure.OTHER) }
            } finally {
                installPreparing.set(false)
            }
        }
    }

    private fun inspect(context: Context, file: File): InstallFailure? {
        @Suppress("DEPRECATION") // Some Android versions fill only the old field for an APK file.
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val installed = context.packageManager.getPackageInfo(context.packageName, flags)
        val apk = context.packageManager.getPackageArchiveInfo(file.path, flags)
        if (apk == null || apk.packageName != context.packageName) return InstallFailure.UNREADABLE
        return preflight(installed.longVersionCode, signers(installed), apk.longVersionCode, signers(apk))
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certificates = info.signingInfo?.apkContentsSigners ?: info.signatures
        return certificates.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()

    }

    private fun commitSession(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        // Drop earlier attempts; their late results must not overwrite this one.
        sessionId = REPLACING
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = try {
            installer.createSession(params)
        } catch (e: Exception) {
            openWithViewer(context, file)
            return
        }
        sessionId = id
        var committed = false
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                // The system adds the result to this intent, so it has to be mutable.
                val mutability = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val callback = PendingIntent.getBroadcast(
                    context,
                    id,

                    Intent(context, InstallStatusReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutability,
                )
                session.commit(callback.intentSender)
            }
            committed = true
        } finally {
            if (!committed) runCatching { installer.abandonSession(id) }
        }
    }

    private fun openWithViewer(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            mutable.update { it.installing(viewer = true) }
        } catch (e: Exception) {
            mutable.update { it.installFailed(InstallFailure.NO_INSTALLER) }
        }
    }

    internal fun onInstallStatus(context: Context, intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, NO_SESSION)
        // NO_SESSION here means the process restarted, so the result is still wanted.
        if (sessionId != NO_SESSION && id != sessionId) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            mutable.update { it.installResult(status) }

            return
        }
        try {
            val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            context.startActivity(requireNotNull(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            mutable.update { it.installing() }
        } catch (e: Exception) {
            mutable.update { it.installFailed(InstallFailure.NO_INSTALLER) }
        }
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    /** A download from an earlier run, only if it still matches the release. */
    private fun savedApk(context: Context, release: Release): File? = runCatching {
        val file = File(File(context.cacheDir, "updates"), release.apkName)
        if (!file.isFile || file.length() != release.apkSize) return@runCatching null
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        file.takeIf { release.sha256 == null || hex(digest.digest()) == release.sha256 }
    }.getOrNull()

    private fun isNewer(context: Context, release: Release): Boolean {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: return false
        return ReleaseRules.isNewer(release.version, installed)

    }

    private fun parse(json: String): Release? = runCatching {
        val root = JSONObject(json)
        val assets = root.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .first { it.getString("name").endsWith(".apk") }
        val body = if (root.isNull("body")) "" else root.getString("body")
        val name = apk.getString("name")
        Release(
            version = root.getString("tag_name"),
            notes = body.lines().filterNot { it.trim().startsWith("sha256", ignoreCase = true) }
                .joinToString("\n").trim(),
            apkUrl = apk.getString("browser_download_url"),
            apkName = name.replace('/', '_'),
            apkSize = apk.getLong("size"),
            sha256 = ReleaseRules.sha256(body),
        )
    }.getOrNull()

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "AutoVault")
        }

    /** Returns null when the repository has no release yet. */
    private fun fetch(url: String): String? {
        val connection = open(url)
        return try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")

            when (connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().readText()
                404 -> null
                else -> throw IOException("HTTP ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun fetchApk(context: Context, release: Release): File {
        if (!ReleaseRules.isTrustedDownload(release.apkUrl)) throw IOException("Unexpected download address")
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        directory.listFiles()?.forEach { it.delete() }
        val partial = File(directory, "${release.apkName}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = open(release.apkUrl)
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            var received = 0L
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var shown = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        if (received > release.apkSize) throw IOException("Download is larger than the asset")
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)

                        val percent = (received * 100 / release.apkSize).toInt()
                        if (percent != shown) {
                            shown = percent
                            mutable.update { it.copy(progress = percent / 100f) }
                        }
                    }
                }
            }
            if (received != release.apkSize) throw IOException("Incomplete download")
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && hash != release.sha256) throw IOException("Checksum mismatch")
            val archive = context.packageManager.getPackageArchiveInfo(partial.path, 0)
            if (archive?.packageName != context.packageName) throw IOException("Not an AutoVault package")
            val file = File(directory, release.apkName)
            if (!partial.renameTo(file)) throw IOException("Could not save the download")
            return file
        } finally {
            connection.disconnect()
            partial.delete()
        }
    }
}
