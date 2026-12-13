package com.roomba.roombaapk.data.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.roomba.roombaapk.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File

data class AppUpdateInfo(
    val versionName: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkUrl: String?,
    val isNewer: Boolean
)

class GitHubUpdateRepository(private val context: Context) {
    private val http = OkHttpClient()

    suspend fun check(): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Roomba-Android-App")
                .build()
            http.newCall(request).execute().use { response ->
                if (response.code == 404) return@runCatching null
                check(response.isSuccessful) { "GitHub renvoie HTTP ${response.code}" }
                val json = JSONObject(response.body?.string().orEmpty())
                val version = json.optString("tag_name").removePrefix("v")
                val assetUrl = json.optJSONArray("assets")?.let { assets ->
                    (0 until assets.length())
                        .map { assets.getJSONObject(it) }
                        .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                        ?.optString("browser_download_url")
                }?.takeIf { it.isNotBlank() }
                AppUpdateInfo(
                    versionName = version,
                    releaseNotes = json.optString("body", "Aucune note de version."),
                    releasePageUrl = json.optString("html_url"),
                    apkUrl = assetUrl,
                    isNewer = compareVersions(version, BuildConfig.VERSION_NAME) > 0
                )
            }
        }
    }

    suspend fun downloadAndOpenInstaller(apkUrl: String, versionName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val safeVersion = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val updateFile = File(context.getExternalFilesDir(null), "updates/roomba-update-$safeVersion.apk")
            updateFile.parentFile?.mkdirs()
            if (!updateFile.exists() || updateFile.length() == 0L) {
                val request = Request.Builder().url(apkUrl).header("User-Agent", "Roomba-Android-App").build()
                http.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "Téléchargement impossible : HTTP ${response.code}" }
                    val body = response.body ?: error("APK vide")
                    body.byteStream().use { input -> updateFile.outputStream().use(input::copyTo) }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                error("Autorise l’installation pour Roomba, puis appuie à nouveau sur Installer.")
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                updateFile
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    companion object {
        const val RELEASE_API =
            "https://api.github.com/repos/brabra2750/Roomba_APK_Serial_Port_ESP32_Control/releases/latest"

        private fun compareVersions(remote: String, current: String): Int {
            val remoteParts = remote.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
            val currentParts = current.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
            val count = maxOf(remoteParts.size, currentParts.size)
            for (index in 0 until count) {
                val difference = (remoteParts.getOrNull(index) ?: 0) - (currentParts.getOrNull(index) ?: 0)
                if (difference != 0) return difference
            }
            return 0
        }
    }
}
