package com.naituw.humaninloop.android.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Result of verifying a downloaded APK before handing it to Android's package installer.
 */
sealed interface ApkVerifyResult {
    data object Valid : ApkVerifyResult
    data object ChecksumMismatch : ApkVerifyResult
    data object SignatureMismatch : ApkVerifyResult
    data object PackageMismatch : ApkVerifyResult
}

/**
 * Three-layer offline verifier for downloaded APKs:
 * 1. Streaming SHA-256 digest matches the release manifest.
 * 2. Archive `packageName` matches the installed app and `longVersionCode` is strictly newer.
 * 3. Archive signing certificate SHA-256 fingerprints match the currently installed app's signing
 *    certificates, blocking tampered packages and debug/release key mismatches.
 */
object ApkSignatureVerifier {

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return toHexLower(digest.digest())
    }

    fun digestsMatch(expectedHex: String, actualHex: String): Boolean {
        val a = expectedHex.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        val b = actualHex.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        return a.size == 64 && b.size == 64 && MessageDigest.isEqual(a, b)
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha256: String,
        expectedVersionCode: Long,
        currentVersionCode: Long,
    ): ApkVerifyResult {
        if (!apkFile.isFile) return ApkVerifyResult.ChecksumMismatch
        val size = apkFile.length()
        if (size <= 0L || size > AppUpdatePolicy.MAX_APK_BYTES) {
            return ApkVerifyResult.ChecksumMismatch
        }

        // Layer 1: SHA-256 content integrity.
        val actualSha256 = runCatching { sha256Hex(apkFile) }.getOrNull()
            ?: return ApkVerifyResult.ChecksumMismatch
        if (!digestsMatch(expectedSha256, actualSha256)) {
            return ApkVerifyResult.ChecksumMismatch
        }

        // Layer 2 & 3: Package identity, monotonic versionCode, and signing certificate match.
        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: return ApkVerifyResult.PackageMismatch
        if (archiveInfo.packageName != context.packageName) {
            return ApkVerifyResult.PackageMismatch
        }
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveVersionCode <= currentVersionCode || archiveVersionCode < expectedVersionCode) {
            return ApkVerifyResult.PackageMismatch
        }

        val installedInfo = getInstalledPackageInfoCompat(pm, context.packageName)
            ?: return ApkVerifyResult.SignatureMismatch
        val installedDigests = extractSigningCertSha256Set(installedInfo)
        val archiveDigests = extractSigningCertSha256Set(archiveInfo)
        if (installedDigests.isEmpty() || archiveDigests.isEmpty() || installedDigests != archiveDigests) {
            return ApkVerifyResult.SignatureMismatch
        }
        return ApkVerifyResult.Valid
    }

    internal fun extractSigningCertSha256Set(info: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            signingInfo.apkContentsSigners ?: emptyArray()
        } else {
            @Suppress("DEPRECATION")
            info.signatures ?: emptyArray()
        }
        if (signatures.isEmpty()) return emptySet()
        return signatures.mapTo(LinkedHashSet()) { sig ->
            val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            toHexLower(digest)
        }
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, archivePath: String): PackageInfo? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    archivePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()

    private fun getInstalledPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()

    private fun toHexLower(bytes: ByteArray): String {
        val hex = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(out)
    }
}
