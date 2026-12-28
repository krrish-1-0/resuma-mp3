package com.resuma.mp3player.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val mandatory: Boolean = false
)

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

enum class InstallTriggerResult {
    STARTED,
    NEEDS_PERMISSION,
    FAILED
}

object AppUpdater {

    private const val REPO_OWNER = "krrish-1-0"
    private const val REPO_NAME = "resuma-mp3"
    private const val USER_AGENT = "Resuma-Android-Updater/2.1"

    private fun buildVersionJsonUrl(): URL =
        URL("https", "raw.githubusercontent.com", "/$REPO_OWNER/$REPO_NAME/main/version.json")

    private fun buildLatestReleaseApiUrl(): URL =
        URL("https", "api.github.com", "/repos/$REPO_OWNER/$REPO_NAME/releases/latest")

    private fun buildReleaseDownloadUrl(tag: String, fileName: String): String =
        URL("https", "github.com", "/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$fileName").toString()

    suspend fun checkForUpdate(
        currentVersionCode: Int,
        currentVersionName: String
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val fromFeed = runCatching { fetchFromVersionJson() }.getOrNull()
        val info = fromFeed ?: runCatching { fetchFromReleasesApi() }.getOrNull()
            ?: return@withContext UpdateCheckResult.Error("Couldn't reach GitHub update server.")

        val hasNewerCode = info.versionCode > 0 && info.versionCode > currentVersionCode
        val hasNewerName = info.versionCode <= 0 && isNewerSemVer(info.versionName, currentVersionName)

        if ((hasNewerCode || hasNewerName) && info.apkUrl.isNotBlank()) {
            UpdateCheckResult.Available(info)
        } else {
            UpdateCheckResult.UpToDate
        }
    }

    private fun fetchFromVersionJson(): UpdateInfo? {
        val body = httpGetText(buildVersionJsonUrl()) ?: return null
        val json = JSONObject(body)
        val versionCode = json.optInt("versionCode", 0)
        val versionName = json.optString("versionName", "").trim()
        val tag = json.optString("tag", "v$versionName").trim()
        val apkFileName = json.optString("apkFileName", "").trim()
        val directApkUrl = json.optString("apkUrl", "").trim()
        val apkUrl = directApkUrl.ifBlank {
            if (apkFileName.isNotBlank()) buildReleaseDownloadUrl(tag, apkFileName) else ""
        }
        val releaseNotes = json.optString("releaseNotes", "Bug fixes and improvements.").trim()
        val mandatory = json.optBoolean("mandatory", false)
        if (versionName.isBlank() || apkUrl.isBlank()) return null
        return UpdateInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            releaseNotes = releaseNotes,
            mandatory = mandatory
        )
    }

    private fun fetchFromReleasesApi(): UpdateInfo? {
        val body = httpGetText(buildLatestReleaseApiUrl()) ?: return null
        val json = JSONObject(body)
        val tag = json.optString("tag_name", "").removePrefix("v").removePrefix("V").trim()
        val notes = json.optString("body", "New version available on GitHub Releases.").trim()
        val assets = json.optJSONArray("assets") ?: return null
        var apkUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkUrl = asset.optString("browser_download_url", "")
                break
            }
        }
        if (tag.isBlank() || apkUrl.isBlank()) return null
        return UpdateInfo(
            versionCode = 0,
            versionName = tag,
            apkUrl = apkUrl,
            releaseNotes = notes.ifBlank { "New update available." },
            mandatory = false
        )
    }

    private fun httpGetText(url: URL): String? {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { it.delete() }

        val safeVer = info.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val outFile = File(updatesDir, "Resuma-$safeVer.apk")

        var currentUrl = info.apkUrl
        var redirects = 0
        var conn: HttpURLConnection
        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code in 300..399 && redirects < 6) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Redirect without location")
                currentUrl = loc
                redirects++
            } else {
                break
            }
        }

        try {
            if (conn.responseCode !in 200..299) {
                error("Download failed (HTTP ${conn.responseCode})")
            }
            val totalBytes = conn.contentLengthLong
            var downloaded = 0L
            val buffer = ByteArray(16 * 1024)

            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        } else {
                            onProgress(-1f)
                        }
                    }
                    output.flush()
                }
            }
            if (outFile.length() < 100_000L) {
                outFile.delete()
                error("Downloaded file is incomplete.")
            }
            onProgress(1f)
            outFile
        } finally {
            conn.disconnect()
        }
    }

    fun triggerApkInstall(context: Context, apkFile: File): InstallTriggerResult {
        if (!apkFile.exists()) return InstallTriggerResult.FAILED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return InstallTriggerResult.NEEDS_PERMISSION
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(installIntent) }.isSuccess) {
            InstallTriggerResult.STARTED
        } else {
            InstallTriggerResult.FAILED
        }
    }

    private fun isNewerSemVer(remote: String, current: String): Boolean {
        val r = remote.split(".").mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        val c = current.split(".").mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}
