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
    @SerialName("app_name") val appName: String = "AERM",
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

    /**
     * Checks BOTH GitHub Releases version.json (if configured in [SystemConfig.otaManifestUrl])
     * AND the direct Admin Console Firestore release config in [SystemConfig].
     * Returns [MandatoryUpdateInfo] if a newer version is available and mandatory
     * (or if installed versionCode < minSupportedVersionCode).
     */
    suspend fun checkForMandatoryUpdate(systemConfig: SystemConfig?): MandatoryUpdateInfo? {
        if (systemConfig == null) return null
        val currentCode = BuildConfig.VERSION_CODE
        val currentName = BuildConfig.VERSION_NAME

        val candidates = mutableListOf<MandatoryUpdateInfo>()

        // 1. Direct Firestore Admin Console release config
        if (systemConfig.latestVersionCode > currentCode && systemConfig.apkDownloadUrl.isNotBlank()) {
            val mustUpdate = systemConfig.mandatoryUpdate ||
                (systemConfig.minSupportedVersionCode > 0L && currentCode < systemConfig.minSupportedVersionCode)
            if (mustUpdate) {
                val parsedNotes = systemConfig.releaseNotes
                    .lines()
                    .map { it.trim().removePrefix("-").removePrefix("•").trim() }
                    .filter { it.isNotBlank() }
                candidates.add(
                    MandatoryUpdateInfo(
                        appName = "AERM",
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
        }

        // 2. GitHub Releases / Self-hosted version.json manifest
        val manifestUrl = systemConfig.otaManifestUrl.trim()
        if (manifestUrl.startsWith("https://", ignoreCase = true)) {
            val manifest = fetchManifest(manifestUrl)
            if (manifest != null && manifest.versionCode > currentCode && manifest.apkUrl.isNotBlank()) {
                val mustUpdate = manifest.mandatoryUpdate ||
                    (manifest.minimumSupportedVersion > 0L && currentCode < manifest.minimumSupportedVersion)
                if (mustUpdate) {
                    candidates.add(
                        MandatoryUpdateInfo(
                            appName = manifest.appName.ifBlank { "AERM" },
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
        }

        return candidates.maxByOrNull { it.latestVersionCode }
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
