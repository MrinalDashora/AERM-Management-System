package com.example.core

import com.example.BuildConfig
import com.example.data.model.SystemConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
data class OtaManifestJson(
    @SerialName("app_name") val appName: String = "AMS",
    @SerialName("latest_version") val latestVersion: String = "",
    @SerialName("version_code") val versionCode: Long = 0L,
    @SerialName("minimum_supported_version") val minimumSupportedVersion: Long = 0L,
    @SerialName("mandatory_update") val mandatoryUpdate: Boolean = false,
    @SerialName("release_notes") val releaseNotes: List<String> = emptyList(),
    @SerialName("apk_url") val apkUrl: String = "",
    @SerialName("sha256") val sha256: String = ""
)

data class MandatoryUpdateInfo(
    val appName: String,
    val currentVersionName: String,
    val currentVersionCode: Int,
    val latestVersionName: String,
    val latestVersionCode: Long,
    val minSupportedVersionCode: Long,
    val isMandatory: Boolean,
    val releaseNotes: List<String>,
    val apkUrl: String,
    val sha256: String,
    val sourceLabel: String
)

object OtaUpdateManager {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val otaCodeRegex = Regex("""(?i)(?:ota_code_|build\s+|code\s*)(\d+)""")
    private val semVerInTextRegex = Regex("""(?i)(?:ota_(?:code_\d+_)?v?|v)(\d+(?:\.\d+)+)""")

    /**
     * Compares two dot-separated semantic version strings (e.g. "1.6" vs "1.5", "1.10" vs "1.9").
     * Returns > 0 if [remote] is newer than [current], 0 if equal, < 0 if [remote] is older,
     * or null if either string is not a valid numeric version.
     */
    fun compareSemVer(remote: String, current: String): Int? {
        val rParts = parseSemVerParts(remote) ?: return null
        val cParts = parseSemVerParts(current) ?: return null
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val cv = cParts.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    private fun parseSemVerParts(raw: String): List<Int>? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-").trim()
        if (cleaned.isBlank()) return null
        val parts = cleaned.split(".")
        if (parts.isEmpty()) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return nums
    }

    /**
     * Determines whether an OTA release should trigger the mandatory update overlay on this device.
     * Prevents false "Please update app" lockouts after the user has already installed the matching
     * (or a newer) versionName, even if an admin mistyped versionCode in Firestore.
     */
    private fun shouldRequireUpdate(
        remoteVersionName: String,
        remoteVersionCode: Long,
        minSupportedVersionCode: Long,
        mandatoryUpdate: Boolean,
        apkUrl: String,
        currentName: String,
        currentCode: Int
    ): Boolean {
        if (apkUrl.isBlank()) return false

        val cleanRemoteName = remoteVersionName.trim().removePrefix("v").removePrefix("V")
        val semVerCmp = compareSemVer(cleanRemoteName, currentName)

        // If the installed versionName is ALREADY equal to or newer than the published release name,
        // the user has already updated — never trap them in a mandatory update loop.
        if (semVerCmp != null && semVerCmp <= 0) {
            return false
        }

        val isNewerByVersionOrCode = if (semVerCmp != null) {
            // Remote semver is strictly newer than installed semver
            remoteVersionCode <= 0L || remoteVersionCode > currentCode
        } else {
            remoteVersionCode > currentCode
        }

        if (!isNewerByVersionOrCode) return false

        return mandatoryUpdate || (minSupportedVersionCode > 0L && currentCode < minSupportedVersionCode)
    }

    /**
     * Returns true when a notification is an OTA "Please update app" alert targeting a version
     * that is ALREADY installed on this device (or older), so stale update notifications are
     * immediately silenced and auto-marked as read after installing an update.
     */
    fun isNotificationForInstalledOrOlderVersion(
        type: String,
        referenceId: String,
        title: String,
        body: String,
        currentName: String = BuildConfig.VERSION_NAME,
        currentCode: Int = BuildConfig.VERSION_CODE
    ): Boolean {
        val ref = referenceId.trim()
        val isOtaNotif = ref.startsWith("ota_", ignoreCase = true) ||
            title.contains("App Update Available", ignoreCase = true) ||
            body.contains("Please update AERM", ignoreCase = true) ||
            body.contains("Please update the app", ignoreCase = true)
        if (!isOtaNotif) return false

        val combined = "$ref $title $body"

        val targetSemVer = semVerInTextRegex.find(combined)?.groupValues?.getOrNull(1)
        if (!targetSemVer.isNullOrBlank()) {
            val cmp = compareSemVer(targetSemVer, currentName)
            if (cmp != null) {
                return cmp <= 0
            }
        }

        val targetCode = otaCodeRegex.find(combined)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (targetCode != null && targetCode > 0L) {
            return targetCode <= currentCode
        }

        return false
    }

    /**
     * Checks BOTH GitHub Releases version.json (if configured in [SystemConfig.otaManifestUrl])
     * AND the direct Admin Console Firestore release config in [SystemConfig].
     * Returns [MandatoryUpdateInfo] if a genuinely newer version is available and mandatory
     * (or if installed versionCode < minSupportedVersionCode).
     */
    suspend fun checkForMandatoryUpdate(systemConfig: SystemConfig?): MandatoryUpdateInfo? {
        if (systemConfig == null) return null
        val currentCode = BuildConfig.VERSION_CODE
        val currentName = BuildConfig.VERSION_NAME

        val candidates = mutableListOf<MandatoryUpdateInfo>()

        // 1. Direct Firestore Admin Console release config
        if (shouldRequireUpdate(
                remoteVersionName = systemConfig.latestVersionName,
                remoteVersionCode = systemConfig.latestVersionCode,
                minSupportedVersionCode = systemConfig.minSupportedVersionCode,
                mandatoryUpdate = systemConfig.mandatoryUpdate,
                apkUrl = systemConfig.apkDownloadUrl,
                currentName = currentName,
                currentCode = currentCode
            )
        ) {
            val parsedNotes = systemConfig.releaseNotes
                .lines()
                .map { it.trim().removePrefix("-").removePrefix("•").trim() }
                .filter { it.isNotBlank() }
            candidates.add(
                MandatoryUpdateInfo(
                    appName = "AMS",
                    currentVersionName = currentName,
                    currentVersionCode = currentCode,
                    latestVersionName = systemConfig.latestVersionName
                        .trim()
                        .removePrefix("v")
                        .removePrefix("V")
                        .ifBlank { systemConfig.latestVersionCode.toString() },
                    latestVersionCode = systemConfig.latestVersionCode,
                    minSupportedVersionCode = systemConfig.minSupportedVersionCode,
                    isMandatory = true,
                    releaseNotes = parsedNotes,
                    apkUrl = systemConfig.apkDownloadUrl.trim(),
                    sha256 = systemConfig.apkSha256.trim(),
                    sourceLabel = "Admin Console"
                )
            )
        }

        // 2. GitHub Releases / Self-hosted version.json manifest
        val manifestUrl = systemConfig.otaManifestUrl.trim()
        if (manifestUrl.startsWith("https://", ignoreCase = true)) {
            val manifest = fetchManifest(manifestUrl)
            if (manifest != null && shouldRequireUpdate(
                    remoteVersionName = manifest.latestVersion,
                    remoteVersionCode = manifest.versionCode,
                    minSupportedVersionCode = manifest.minimumSupportedVersion,
                    mandatoryUpdate = manifest.mandatoryUpdate,
                    apkUrl = manifest.apkUrl,
                    currentName = currentName,
                    currentCode = currentCode
                )
            ) {
                candidates.add(
                    MandatoryUpdateInfo(
                        appName = manifest.appName.ifBlank { "AMS" },
                        currentVersionName = currentName,
                        currentVersionCode = currentCode,
                        latestVersionName = manifest.latestVersion
                            .trim()
                            .removePrefix("v")
                            .removePrefix("V")
                            .ifBlank { manifest.versionCode.toString() },
                        latestVersionCode = manifest.versionCode,
                        minSupportedVersionCode = manifest.minimumSupportedVersion,
                        isMandatory = true,
                        releaseNotes = manifest.releaseNotes.filter { it.isNotBlank() },
                        apkUrl = manifest.apkUrl.trim(),
                        sha256 = manifest.sha256.trim(),
                        sourceLabel = "Release Manifest"
                    )
                )
            }
        }

        return candidates.maxByOrNull { it.latestVersionCode }
    }

    private val githubReleaseTagRegex =
        Regex("""^https?://github\.com/([^/]+)/([^/]+)/releases/(?:tag|expanded_assets)/([^/?#]+)""", RegexOption.IGNORE_CASE)
    private val githubReleaseLatestRegex =
        Regex("""^https?://github\.com/([^/]+)/([^/]+)(?:/releases(?:/latest)?)?/?(?:\?.*)?(?:#.*)?$""", RegexOption.IGNORE_CASE)
    private val githubApkHrefRegex =
        Regex("""href="(/[^/]+/[^/]+/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
    private val driveFileIdRegex =
        Regex("""drive\.google\.com/(?:file/d/|open\?id=|uc\?(?:[^#]*&)?id=)([a-zA-Z0-9_-]{10,})""", RegexOption.IGNORE_CASE)

    @Serializable
    private data class GitHubReleaseResponse(
        val assets: List<GitHubReleaseAsset> = emptyList()
    )

    @Serializable
    private data class GitHubReleaseAsset(
        val name: String = "",
        @SerialName("browser_download_url") val browserDownloadUrl: String = ""
    )

    /**
     * Converts GitHub Release page URLs (e.g. /releases/tag/..., /releases/latest, /releases,
     * or bare repo URLs) and Google Drive share/view links into direct .apk download URLs
     * so Chrome starts auto-downloading the APK immediately without showing any GitHub webpage.
     */
    suspend fun resolveDirectApkDownloadUrl(rawUrl: String): String = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return@withContext trimmed
        val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        // 1. Already a direct .apk asset URL (e.g. GitHub /releases/download/.../*.apk)
        val pathWithoutQuery = normalized.substringBefore('?').substringBefore('#')
        if (pathWithoutQuery.endsWith(".apk", ignoreCase = true)) {
            return@withContext normalized
        }

        // 2. Google Drive share/view link -> direct instant download endpoint
        driveFileIdRegex.find(normalized)?.groupValues?.getOrNull(1)?.let { fileId ->
            return@withContext "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
        }

        // 3. GitHub Release page (/releases/tag/<tag>, /releases/latest, /releases, or repo URL)
        val tagMatch = githubReleaseTagRegex.find(normalized)
        val latestMatch = if (tagMatch == null) githubReleaseLatestRegex.find(normalized) else null
        val owner = tagMatch?.groupValues?.getOrNull(1) ?: latestMatch?.groupValues?.getOrNull(1)
        val repo = tagMatch?.groupValues?.getOrNull(2) ?: latestMatch?.groupValues?.getOrNull(2)
        val tag = tagMatch?.groupValues?.getOrNull(3)

        if (!owner.isNullOrBlank() && !repo.isNullOrBlank()) {
            val apiUrl = if (!tag.isNullOrBlank()) {
                "https://api.github.com/repos/$owner/$repo/releases/tags/$tag"
            } else {
                "https://api.github.com/repos/$owner/$repo/releases/latest"
            }

            // 3a. Primary: GitHub Releases JSON API
            val resolvedFromApi = runCatching {
                val req = Request.Builder()
                    .url(apiUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "AERM-AMS-Android")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bodyStr = resp.body?.string().orEmpty()
                    if (bodyStr.isBlank()) return@use null
                    val release = json.decodeFromString<GitHubReleaseResponse>(bodyStr)
                    release.assets
                        .firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank() }
                        ?.browserDownloadUrl
                        ?.trim()
                }
            }.getOrNull()
            if (!resolvedFromApi.isNullOrBlank()) {
                return@withContext resolvedFromApi
            }

            // 3b. Fallback (zero API rate limit): fetch GitHub expanded_assets / release HTML
            val htmlCandidates = buildList {
                if (!tag.isNullOrBlank()) {
                    add("https://github.com/$owner/$repo/releases/expanded_assets/$tag")
                    add("https://github.com/$owner/$repo/releases/tag/$tag")
                } else {
                    add("https://github.com/$owner/$repo/releases/latest")
                }
            }
            for (htmlUrl in htmlCandidates) {
                val resolvedFromHtml = runCatching {
                    val req = Request.Builder()
                        .url(htmlUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AERM-AMS")
                        .header("Cache-Control", "no-cache")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val finalUrl = resp.request.url.toString()
                        val html = resp.body?.string().orEmpty()
                        githubApkHrefRegex.find(html)?.groupValues?.getOrNull(1)?.let { href ->
                            return@use "https://github.com$href"
                        }
                        // If /releases/latest redirected to /releases/tag/<resolvedTag>, check its expanded_assets
                        val redirectedTag = githubReleaseTagRegex.find(finalUrl)?.groupValues?.getOrNull(3)
                        if (!redirectedTag.isNullOrBlank() && tag.isNullOrBlank()) {
                            val expReq = Request.Builder()
                                .url("https://github.com/$owner/$repo/releases/expanded_assets/$redirectedTag")
                                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AERM-AMS")
                                .get()
                                .build()
                            client.newCall(expReq).execute().use { expResp ->
                                if (!expResp.isSuccessful) return@use null
                                val expHtml = expResp.body?.string().orEmpty()
                                githubApkHrefRegex.find(expHtml)?.groupValues?.getOrNull(1)?.let { href ->
                                    return@use "https://github.com$href"
                                }
                            }
                        }
                        null
                    }
                }.getOrNull()
                if (!resolvedFromHtml.isNullOrBlank()) {
                    return@withContext resolvedFromHtml
                }
            }
        }

        normalized
    }

    private suspend fun fetchManifest(url: String): OtaManifestJson? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) return@use null
                json.decodeFromString<OtaManifestJson>(bodyStr)
            }
        }.getOrNull()
    }
}
