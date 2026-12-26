package com.naituw.humaninloop.android.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleManifestJson(
        schemaVersion: Int = 1,
        versionName: String = "0.23.0",
        versionCode: Long = 2300L,
        minSdk: Int = 26,
        apkUrl: String = "https://github.com/Naituw/AskHuman/releases/download/v0.23.0/AskHuman-0.23.0-android.apk",
        sha256: String = "a".repeat(64),
        sizeBytes: Long = 10_485_760L,
        notes: String = "## Release Notes\n- In-app updates",
    ): String = """
        {
          "schemaVersion": $schemaVersion,
          "versionName": "$versionName",
          "versionCode": $versionCode,
          "minSdk": $minSdk,
          "apkFileName": "AskHuman-$versionName-android.apk",
          "apkUrl": "$apkUrl",
          "sha256": "$sha256",
          "sizeBytes": $sizeBytes,
          "notes": ${org.json.JSONObject.quote(notes)},
          "extraFutureField": true
        }
    """.trimIndent()

    @Test
    fun parseAndValidateManifestAcceptsValidPayloadAndRejectsUnsafeInputs() {
        val valid = AppUpdatePolicy.parseAndValidateManifest(sampleManifestJson(sha256 = "A".repeat(64)))
        assertNotNull(valid)
        assertEquals("0.23.0", valid!!.versionName)
        assertEquals(2300L, valid.versionCode)
        assertEquals("a".repeat(64), valid.sha256)

        // Unsupported schema version
        assertNull(AppUpdatePolicy.parseAndValidateManifest(sampleManifestJson(schemaVersion = 2)))
        // Non-HTTPS URL
        assertNull(
            AppUpdatePolicy.parseAndValidateManifest(
                sampleManifestJson(apkUrl = "http://github.com/Naituw/AskHuman/releases/download/v0.23.0/app.apk"),
            ),
        )
        // Untrusted host
        assertNull(
            AppUpdatePolicy.parseAndValidateManifest(
                sampleManifestJson(apkUrl = "https://example.invalid/AskHuman-0.23.0-android.apk"),
            ),
        )
        // Malformed SHA-256
        assertNull(AppUpdatePolicy.parseAndValidateManifest(sampleManifestJson(sha256 = "not-hex")))
        // Oversized APK
        assertNull(
            AppUpdatePolicy.parseAndValidateManifest(
                sampleManifestJson(sizeBytes = AppUpdatePolicy.MAX_APK_BYTES + 1L),
            ),
        )
    }

    @Test
    fun evaluateUpdateHandlesVersionMinSdkAndSkippedPreference() {
        val manifest = AppUpdatePolicy.parseAndValidateManifest(sampleManifestJson(versionCode = 2300L, minSdk = 28))!!

        assertEquals(
            AppUpdateEvaluation.UpToDate,
            AppUpdatePolicy.evaluateUpdate(manifest, currentVersionCode = 2300L, deviceSdkInt = 35, skippedVersionCode = null, manual = true),
        )
        assertEquals(
            AppUpdateEvaluation.UpToDate,
            AppUpdatePolicy.evaluateUpdate(manifest, currentVersionCode = 2400L, deviceSdkInt = 35, skippedVersionCode = null, manual = true),
        )
        assertEquals(
            AppUpdateEvaluation.IncompatibleSdk(manifest, 28),
            AppUpdatePolicy.evaluateUpdate(manifest, currentVersionCode = 2201L, deviceSdkInt = 26, skippedVersionCode = null, manual = true),
        )
        assertEquals(
            AppUpdateEvaluation.Skipped(manifest),
            AppUpdatePolicy.evaluateUpdate(manifest, currentVersionCode = 2201L, deviceSdkInt = 35, skippedVersionCode = 2300L, manual = false),
        )
        assertEquals(
            AppUpdateEvaluation.Available(manifest),
            AppUpdatePolicy.evaluateUpdate(manifest, currentVersionCode = 2201L, deviceSdkInt = 35, skippedVersionCode = 2300L, manual = true),
        )
    }

    @Test
    fun shouldAutoCheckHonorsFlagsAndCooldown() {
        val now = 1_000_000_000L
        assertTrue(AppUpdatePolicy.shouldAutoCheck(autoCheckEnabled = true, isDemoMode = false, isOnline = true, lastCheckMs = 0L, nowMs = now))
        assertFalse(AppUpdatePolicy.shouldAutoCheck(autoCheckEnabled = false, isDemoMode = false, isOnline = true, lastCheckMs = 0L, nowMs = now))
        assertFalse(AppUpdatePolicy.shouldAutoCheck(autoCheckEnabled = true, isDemoMode = true, isOnline = true, lastCheckMs = 0L, nowMs = now))
        assertFalse(AppUpdatePolicy.shouldAutoCheck(autoCheckEnabled = true, isDemoMode = false, isOnline = false, lastCheckMs = 0L, nowMs = now))
        assertFalse(
            AppUpdatePolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                isDemoMode = false,
                isOnline = true,
                lastCheckMs = now - AppUpdatePolicy.AUTO_CHECK_INTERVAL_MS + 1_000L,
                nowMs = now,
            ),
        )
        assertTrue(
            AppUpdatePolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                isDemoMode = false,
                isOnline = true,
                lastCheckMs = now - AppUpdatePolicy.AUTO_CHECK_INTERVAL_MS,
                nowMs = now,
            ),
        )
    }

    @Test
    fun safeApkFileNameSanitizesTraversalAndSpecialCharacters() {
        val name = AppUpdatePolicy.safeApkFileName("../../0.23.0+beta/test", 2300L)
        assertFalse(name.contains("/"))
        assertFalse(name.contains(".."))
        assertTrue(name.endsWith("-2300.apk"))
    }

    @Test
    fun sha256HexAndConstantTimeComparisonMatchExpectedDigest() {
        val file = File(tempFolder.root, "sample.apk").apply { writeText("askhuman-apk-bytes") }
        val actual = ApkSignatureVerifier.sha256Hex(file)
        assertEquals(64, actual.length)
        assertTrue(ApkSignatureVerifier.digestsMatch(actual.uppercase(), actual))
        assertFalse(ApkSignatureVerifier.digestsMatch("0".repeat(64), actual))
        assertFalse(ApkSignatureVerifier.digestsMatch("short", actual))
    }

    @Test
    fun managerChecksDownloadsVerifiesAndResumesInstallAfterPermissionGrant() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val updatesDir = File(tempFolder.root, "updates").apply { mkdirs() }
        val staleApk = File(updatesDir, "AskHuman-0.21.0-2100.apk").apply { writeText("old") }
        val payload = "synthetic-signed-apk-content".toByteArray()
        val tempExpected = File(tempFolder.root, "expected.bin").apply { writeBytes(payload) }
        val expectedSha = ApkSignatureVerifier.sha256Hex(tempExpected)

        var downloadCount = 0
        var permissionGranted = false
        var launchedFile: File? = null
        var recordedCheckMs = 0L
        var discoveredVersion: String? = null

        val fakeTransport = object : UpdateHttpTransport {
            override suspend fun fetchText(url: String, maxBytes: Int): String =
                sampleManifestJson(sha256 = expectedSha, sizeBytes = payload.size.toLong())

            override suspend fun downloadToFile(
                url: String,
                destination: File,
                maxBytes: Long,
                onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
            ) {
                downloadCount += 1
                destination.parentFile?.mkdirs()
                destination.writeBytes(payload)
                onProgress(payload.size.toLong(), payload.size.toLong())
            }
        }

        val manager = AppUpdateManager(
            appContext = RuntimeEnvironment.getApplication(),
            scope = this,
            currentVersionCode = 2201L,
            currentVersionName = "0.22.1",
            transport = fakeTransport,
            verifyApk = { file, manifest ->
                val actual = ApkSignatureVerifier.sha256Hex(file)
                if (ApkSignatureVerifier.digestsMatch(manifest.normalizedSha256, actual)) {
                    ApkVerifyResult.Valid
                } else {
                    ApkVerifyResult.ChecksumMismatch
                }
            },
            canRequestInstalls = { permissionGranted },
            launchInstaller = { file ->
                launchedFile = file
                true
            },
            updatesDir = updatesDir,
            deviceSdkInt = 35,
            clockMs = { 123_456L },
            ioDispatcher = dispatcher,
            onCheckCompleted = { recordedCheckMs = it },
            onUpdateDiscovered = { m, _ -> discoveredVersion = m.versionName },
        )

        manager.checkForUpdates(manual = false)
        advanceUntilIdle()
        assertEquals(123_456L, recordedCheckMs)
        assertEquals("0.23.0", discoveredVersion)
        assertTrue(manager.state.value is AppUpdateState.Available)

        // First download pauses at PermissionRequired because unknown sources is not yet granted.
        manager.downloadAndInstall()
        advanceUntilIdle()
        assertEquals(1, downloadCount)
        assertFalse("Stale APKs should be pruned after verification", staleApk.exists())
        val permState = manager.state.value as AppUpdateState.PermissionRequired
        assertTrue(File(permState.apkPath).isFile)
        assertNull(launchedFile)

        // Grant permission and simulate Activity.onResume().
        permissionGranted = true
        manager.retryInstallIfPermitted()
        assertTrue(manager.state.value is AppUpdateState.ReadyToInstall)
        assertEquals(permState.apkPath, launchedFile?.absolutePath)

        // Calling downloadAndInstall again reuses the verified cached APK without re-downloading.
        launchedFile = null
        manager.downloadAndInstall()
        advanceUntilIdle()
        assertEquals(1, downloadCount)
        assertEquals(permState.apkPath, launchedFile?.absolutePath)
    }

    @Test
    fun managerDeletesTamperedApkOnChecksumOrSignatureMismatchAndHandlesQuietVsManualErrors() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val updatesDir = File(tempFolder.root, "updates-bad").apply { mkdirs() }
        var failNetwork = true
        var verifyOutcome: ApkVerifyResult = ApkVerifyResult.ChecksumMismatch

        val fakeTransport = object : UpdateHttpTransport {
            override suspend fun fetchText(url: String, maxBytes: Int): String {
                if (failNetwork) throw IOException("offline")
                return sampleManifestJson()
            }

            override suspend fun downloadToFile(
                url: String,
                destination: File,
                maxBytes: Long,
                onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
            ) {
                destination.parentFile?.mkdirs()
                destination.writeText("tampered-apk")
                onProgress(12L, 12L)
            }
        }

        val manager = AppUpdateManager(
            appContext = RuntimeEnvironment.getApplication(),
            scope = this,
            currentVersionCode = 2201L,
            currentVersionName = "0.22.1",
            transport = fakeTransport,
            verifyApk = { _, _ -> verifyOutcome },
            canRequestInstalls = { true },
            launchInstaller = { true },
            updatesDir = updatesDir,
            deviceSdkInt = 35,
            ioDispatcher = dispatcher,
        )

        // Quiet check fails silently back to Idle.
        manager.checkForUpdates(manual = false)
        advanceUntilIdle()
        assertEquals(AppUpdateState.Idle, manager.state.value)

        // Manual check surfaces NETWORK error.
        manager.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertEquals(AppUpdateErrorKind.NETWORK, (manager.state.value as AppUpdateState.Failed).kind)

        // Recover network and verify checksum mismatch deletes partial download.
        failNetwork = false
        manager.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertTrue(manager.state.value is AppUpdateState.Available)

        manager.downloadAndInstall()
        advanceUntilIdle()
        assertEquals(AppUpdateErrorKind.CHECKSUM_MISMATCH, (manager.state.value as AppUpdateState.Failed).kind)
        assertTrue("Tampered download must be removed", updatesDir.listFiles().orEmpty().isEmpty())

        // Signature mismatch also removes file and reports SIGNATURE_MISMATCH.
        verifyOutcome = ApkVerifyResult.SignatureMismatch
        manager.downloadAndInstall()
        advanceUntilIdle()
        assertEquals(AppUpdateErrorKind.SIGNATURE_MISMATCH, (manager.state.value as AppUpdateState.Failed).kind)
        assertTrue("Mismatched-signature APK must be removed", updatesDir.listFiles().orEmpty().isEmpty())
    }
}
