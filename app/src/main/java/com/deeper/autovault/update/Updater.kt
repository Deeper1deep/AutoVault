package com.deeper.autovault.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.core.content.FileProvider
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
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

enum class UpdateProblem { NONE, CHECK_FAILED, DOWNLOAD_FAILED, UP_TO_DATE }

data class UpdateState(
    val available: Release? = null,
    val checking: Boolean = false,
    /** 0..1 while downloading, otherwise null. */
    val progress: Float? = null,
    val downloaded: File? = null,
    val problem: UpdateProblem = UpdateProblem.NONE,
)

/** The only code in the app that opens a network connection. */
object Updater {
    private const val LATEST = "https://api.github.com/repos/Deeper1deep/AutoVault/releases/latest"
    private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    private val LAST_CHECK = longPreferencesKey("update_last_check")
    private val CACHED = stringPreferencesKey("update_release")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(UpdateState())
    val state = mutable.asStateFlow()

    /** Shows the last known release and, at most once a day, asks GitHub again. */
    fun checkIfDue(context: Context, automatic: Boolean) {
        val app = context.applicationContext
        scope.launch {
            val prefs = app.dataStore.data.first()
            val cached = prefs[CACHED]?.let { parse(it) }?.takeIf { isNewer(app, it) }
            if (cached != null && mutable.value.available == null) {
                mutable.value = mutable.value.copy(available = cached)
            }
            val since = System.currentTimeMillis() - (prefs[LAST_CHECK] ?: 0)
            if (automatic && (since >= CHECK_INTERVAL_MS || since < 0)) check(app, manual = false)
        }
    }

    fun checkNow(context: Context) {
        val app = context.applicationContext
        scope.launch { check(app, manual = true) }
    }

    private suspend fun check(context: Context, manual: Boolean) {
        if (mutable.value.checking || mutable.value.progress != null) return
        mutable.value = mutable.value.copy(checking = true, problem = UpdateProblem.NONE)
        context.dataStore.edit { it[LAST_CHECK] = System.currentTimeMillis() }
        try {
            val json = fetch(LATEST)
            val release = json?.let { parse(it) }?.takeIf { isNewer(context, it) }
            context.dataStore.edit { if (release == null) it.remove(CACHED) else it[CACHED] = json!! }
            mutable.value = UpdateState(
                available = release,
                problem = if (release == null && manual) UpdateProblem.UP_TO_DATE else UpdateProblem.NONE,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline is normal: stay quiet unless the user asked.
            mutable.value = mutable.value.copy(
                checking = false,
                problem = if (manual) UpdateProblem.CHECK_FAILED else UpdateProblem.NONE,
            )
        }
    }

    fun download(context: Context) {
        val app = context.applicationContext
        val release = mutable.value.available ?: return
        if (mutable.value.progress != null) return
        mutable.value = mutable.value.copy(progress = 0f, problem = UpdateProblem.NONE)
        scope.launch {
            try {
                val file = fetchApk(app, release)
                mutable.value = mutable.value.copy(progress = null, downloaded = file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(progress = null, problem = UpdateProblem.DOWNLOAD_FAILED)
            }
        }
    }

    /**
     * Opens the system installer, or first the "install unknown apps" switch. Android always
     * asks the user to confirm; nothing is installed silently.
     */
    fun install(activity: Context) {
        val file = mutable.value.downloaded ?: return
        if (!file.exists()) {
            mutable.value = mutable.value.copy(downloaded = null)
            return
        }
        if (!activity.packageManager.canRequestPackageInstalls()) {
            activity.startActivity(
                Intent(
                    SystemSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}"),
                ),
            )
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
        activity.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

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
                            mutable.value = mutable.value.copy(progress = percent / 100f)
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
