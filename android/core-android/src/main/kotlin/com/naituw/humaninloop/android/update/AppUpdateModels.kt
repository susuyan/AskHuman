package com.naituw.humaninloop.android.update

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.util.Locale

/**
 * Signed release descriptor published as `android-latest.json` on GitHub Releases.
 */
@Immutable
@Serializable
data class AppUpdateManifest(
    val schemaVersion: Int = 1,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int = 26,
    val apkFileName: String = "",
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long? = null,
    val notes: String = "",
    val publishedAt: String? = null,
) {
    val normalizedSha256: String
        get() = sha256.trim().lowercase(Locale.ROOT)
}

/**
 * Result of comparing a validated [AppUpdateManifest] against the currently installed build.
 */
sealed interface AppUpdateEvaluation {
    data object UpToDate : AppUpdateEvaluation
    data class Available(val manifest: AppUpdateManifest) : AppUpdateEvaluation
    data class Skipped(val manifest: AppUpdateManifest) : AppUpdateEvaluation
    data class IncompatibleSdk(val manifest: AppUpdateManifest, val requiredMinSdk: Int) : AppUpdateEvaluation
}

/**
 * Categorized update failure surfaced in Settings with localized copy.
 */
enum class AppUpdateErrorKind {
    NETWORK,
    INVALID_MANIFEST,
    INCOMPATIBLE_SDK,
    DOWNLOAD_FAILED,
    CHECKSUM_MISMATCH,
    SIGNATURE_MISMATCH,
    PACKAGE_MISMATCH,
    INSTALL_LAUNCH_FAILED,
}

/**
 * Observable state machine for Android in-app APK updates.
 */
@Immutable
sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data class Checking(val manual: Boolean) : AppUpdateState
    data class UpToDate(val checkedAtMs: Long) : AppUpdateState
    data class Available(val manifest: AppUpdateManifest) : AppUpdateState
    data class Downloading(
        val manifest: AppUpdateManifest,
        val downloadedBytes: Long,
        val totalBytes: Long?,
    ) : AppUpdateState {
        val progressFraction: Float?
            get() {
                val total = totalBytes?.takeIf { it > 0L } ?: return null
                return (downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
    }

    data class Verifying(val manifest: AppUpdateManifest) : AppUpdateState
    data class ReadyToInstall(val manifest: AppUpdateManifest, val apkPath: String) : AppUpdateState
    data class PermissionRequired(val manifest: AppUpdateManifest, val apkPath: String) : AppUpdateState
    data class Failed(
        val kind: AppUpdateErrorKind,
        val manifest: AppUpdateManifest? = null,
        val requiredMinSdk: Int? = null,
    ) : AppUpdateState
}

/**
 * Pure policy, manifest validation, host allowlist, and version comparison logic for APK updates.
 */
object AppUpdatePolicy {
    const val SUPPORTED_SCHEMA_VERSION: Int = 1
    const val DEFAULT_UPDATE_REPO: String = "susuyan/AskHuman"
    const val DEFAULT_MANIFEST_URL: String =
        "https://github.com/susuyan/AskHuman/releases/latest/download/android-latest.json"
    const val DEFAULT_RELEASES_PAGE_URL: String =
        "https://github.com/susuyan/AskHuman/releases/latest"

    fun manifestUrlForRepo(repo: String): String {
        val slug = repo.trim().trim('/').ifEmpty { DEFAULT_UPDATE_REPO }
        return "https://github.com/$slug/releases/latest/download/android-latest.json"
    }

    fun releasesPageUrlForRepo(repo: String): String {
        val slug = repo.trim().trim('/').ifEmpty { DEFAULT_UPDATE_REPO }
        return "https://github.com/$slug/releases/latest"
    }
    const val AUTO_CHECK_INTERVAL_MS: Long = 12L * 60L * 60L * 1000L
    const val MAX_MANIFEST_BYTES: Int = 256 * 1024
    const val MAX_APK_BYTES: Long = 200L * 1024L * 1024L

    val DEFAULT_ALLOWED_HOSTS: Set<String> = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val SAFE_FILENAME_CHARS = Regex("[^A-Za-z0-9._-]")
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    /**
     * Enforces HTTPS and restricts update endpoints and redirect targets to trusted hosts.
     */
    fun isAllowedHttpsUrl(
        rawUrl: String,
        allowedHosts: Set<String> = DEFAULT_ALLOWED_HOSTS,
    ): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return false
        return host in allowedHosts
    }

    /**
     * Parses and strictly validates an `android-latest.json` payload. Returns `null` when malformed
     * or violating security bounds (schema, SHA-256 format, HTTPS host allowlist, APK size cap).
     */
    fun parseAndValidateManifest(
        rawJson: String,
        allowedHosts: Set<String> = DEFAULT_ALLOWED_HOSTS,
    ): AppUpdateManifest? {
        if (rawJson.isBlank() || rawJson.toByteArray(Charsets.UTF_8).size > MAX_MANIFEST_BYTES) {
            return null
        }
        val parsed = runCatching { json.decodeFromString(AppUpdateManifest.serializer(), rawJson) }
            .getOrNull() ?: return null
        if (parsed.schemaVersion != SUPPORTED_SCHEMA_VERSION) return null
        if (parsed.versionName.isBlank()) return null
        if (parsed.versionCode <= 0L) return null
        if (parsed.minSdk < 21 || parsed.minSdk > 99) return null
        if (!SHA256_REGEX.matches(parsed.sha256.trim())) return null
        if (!isAllowedHttpsUrl(parsed.apkUrl, allowedHosts)) return null
        val size = parsed.sizeBytes
        if (size != null && (size <= 0L || size > MAX_APK_BYTES)) return null
        return parsed.copy(
            versionName = parsed.versionName.trim(),
            apkFileName = parsed.apkFileName.trim(),
            apkUrl = parsed.apkUrl.trim(),
            sha256 = parsed.normalizedSha256,
            notes = parsed.notes.trim(),
        )
    }

    /**
     * Decides whether a quiet background/foreground check should run now.
     */
    fun shouldAutoCheck(
        autoCheckEnabled: Boolean,
        isDemoMode: Boolean,
        isOnline: Boolean,
        lastCheckMs: Long,
        nowMs: Long,
        intervalMs: Long = AUTO_CHECK_INTERVAL_MS,
    ): Boolean {
        if (!autoCheckEnabled || isDemoMode || !isOnline) return false
        if (lastCheckMs <= 0L) return true
        val elapsed = nowMs - lastCheckMs
        return elapsed < 0L || elapsed >= intervalMs
    }

    /**
     * Compares a validated remote [manifest] against the installed build and device API level.
     */
    fun evaluateUpdate(
        manifest: AppUpdateManifest,
        currentVersionCode: Long,
        deviceSdkInt: Int,
        skippedVersionCode: Long?,
        manual: Boolean,
    ): AppUpdateEvaluation {
        if (manifest.versionCode <= currentVersionCode) {
            return AppUpdateEvaluation.UpToDate
        }
        if (manifest.minSdk > deviceSdkInt) {
            return AppUpdateEvaluation.IncompatibleSdk(manifest, manifest.minSdk)
        }
        if (!manual && skippedVersionCode != null && skippedVersionCode == manifest.versionCode) {
            return AppUpdateEvaluation.Skipped(manifest)
        }
        return AppUpdateEvaluation.Available(manifest)
    }

    /**
     * Produces a safe deterministic cache filename inside `cacheDir/updates/`.
     */
    fun safeApkFileName(versionName: String, versionCode: Long): String {
        val cleanVersion = versionName.trim()
            .replace(SAFE_FILENAME_CHARS, "-")
            .replace(Regex("\\.{2,}"), "-")
            .trim('-', '.')
            .ifEmpty { "update" }
            .take(48)
        return "AskHuman-$cleanVersion-$versionCode.apk"
    }
}
