package com.roomba.roombaapk.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class Esp32FirmwareRelease(
    val versionName: String,
    val binaryUrl: String,
    val releasePageUrl: String,
    val releaseNotes: String,
    val sha256: String?,
    val isNewer: Boolean
)

class Esp32FirmwareUpdateRepository {
    private val releasesApiUrl =
        GitHubUpdateRepository.RELEASE_API.removeSuffix("/latest") + "?per_page=30"
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun findLatest(currentFirmware: String): Result<Esp32FirmwareRelease?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(releasesApiUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Roomba-Android-App")
                    .build()
                http.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "GitHub renvoie HTTP ${response.code}" }
                    val releases = org.json.JSONArray(response.body?.string().orEmpty())
                    for (releaseIndex in 0 until releases.length()) {
                        val release = releases.getJSONObject(releaseIndex)
                        val assets = release.optJSONArray("assets") ?: continue
                        val firmwareAsset = (0 until assets.length())
                            .map { assets.getJSONObject(it) }
                            .firstOrNull { asset ->
                                val name = asset.optString("name")
                                name.endsWith(".bin", ignoreCase = true) &&
                                    (name.startsWith("roomba-esp32", ignoreCase = true) ||
                                        name.startsWith("roomba_esp32", ignoreCase = true))
                            } ?: continue

                        val assetName = firmwareAsset.optString("name")
                        val tagVersion = release.optString("tag_name").removePrefix("v")
                        val versionName = extractVersion(assetName) ?: extractVersion(tagVersion)
                            ?: error("Version introuvable dans $assetName ou le tag GitHub.")
                        val binaryUrl = firmwareAsset.optString("browser_download_url")
                        check(binaryUrl.startsWith("https://")) { "URL du firmware invalide." }
                        return@runCatching Esp32FirmwareRelease(
                            versionName = versionName,
                            binaryUrl = binaryUrl,
                            releasePageUrl = release.optString("html_url"),
                            releaseNotes = release.optString("body", ""),
                            sha256 = firmwareAsset.optString("digest").takeIf { it.startsWith("sha256:") },
                            isNewer = compareVersions(
                                versionName,
                                extractVersion(currentFirmware).orEmpty()
                            ) > 0
                        )
                    }
                    null
                }
            }
        }

    suspend fun download(release: Esp32FirmwareRelease, cacheDir: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeVersion = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val firmwareFile = File(cacheDir, "roomba-esp32-$safeVersion.bin")
                firmwareFile.delete()

                try {
                    val request = Request.Builder()
                        .url(release.binaryUrl)
                        .header("User-Agent", "Roomba-Android-App")
                        .build()
                    http.newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "Téléchargement impossible : HTTP ${response.code}" }
                        val body = response.body ?: error("Le fichier firmware est vide.")
                        check(body.contentLength() <= MAX_FIRMWARE_BYTES) {
                            "Le firmware dépasse la taille maximale autorisée."
                        }
                        body.byteStream().use { input ->
                            firmwareFile.outputStream().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                var total = 0L
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    check(total <= MAX_FIRMWARE_BYTES) {
                                        "Le firmware dépasse la taille maximale autorisée."
                                    }
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                    }
                    check(firmwareFile.length() > 0L) { "Le fichier firmware est vide." }
                    release.sha256?.let { digest ->
                        val expected = digest.substringAfter("sha256:").lowercase()
                        check(sha256(firmwareFile) == expected) {
                            "La vérification SHA-256 du firmware a échoué."
                        }
                    }
                    firmwareFile
                } catch (error: Throwable) {
                    firmwareFile.delete()
                    throw error
                }
            }
        }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extractVersion(value: String): String? =
        VERSION_PATTERN.find(value)?.groupValues?.get(1)

    private fun compareVersions(remote: String, current: String): Int {
        val remoteParts = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val currentParts = current.split('.').map { it.toIntOrNull() ?: 0 }
        val count = maxOf(remoteParts.size, currentParts.size)
        for (index in 0 until count) {
            val difference = (remoteParts.getOrNull(index) ?: 0) - (currentParts.getOrNull(index) ?: 0)
            if (difference != 0) return difference
        }
        return 0
    }

    companion object {
        private const val MAX_FIRMWARE_BYTES = 4L * 1024L * 1024L
        private val VERSION_PATTERN =
            Regex("""(?:^|[-_v])v?(\d+(?:\.\d+){1,2})(?=\.bin$|$)""", RegexOption.IGNORE_CASE)
    }
}
