package com.naituw.humaninloop.android.update

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Pluggable HTTPS transport used by [AppUpdateManager] so unit tests can exercise redirects,
 * progress updates, cancellation, and error paths deterministically without live network I/O.
 */
interface UpdateHttpTransport {
    suspend fun fetchText(url: String, maxBytes: Int): String
    suspend fun downloadToFile(
        url: String,
        destination: File,
        maxBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    )
}

/**
 * Built-in HTTPS-only transport with strict redirect validation (zero extra runtime dependencies).
 */
class HttpsUpdateTransport(
    private val userAgent: String,
    private val allowedHosts: Set<String> = AppUpdatePolicy.DEFAULT_ALLOWED_HOSTS,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) : UpdateHttpTransport {

    override suspend fun fetchText(url: String, maxBytes: Int): String =
        withConnectedStream(url) { connection ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            connection.inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IOException("Manifest exceeds max allowed size ($maxBytes bytes)")
                    }
                    out.write(buf, 0, read)
                }
            }
            out.toString(Charsets.UTF_8.name())
        }

    override suspend fun downloadToFile(
        url: String,
        destination: File,
        maxBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ) {
        withConnectedStream(url) { connection ->
            val contentLength = connection.contentLengthLong.takeIf { it > 0L }
            if (contentLength != null && contentLength > maxBytes) {
                throw IOException("APK exceeds max allowed size ($maxBytes bytes)")
            }
            destination.parentFile?.mkdirs()
            val buf = ByteArray(64 * 1024)
            var downloaded = 0L
            var lastReportedBytes = 0L
            var lastReportedMs = 0L
            onProgress(0L, contentLength)
            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > maxBytes) {
                            throw IOException("Downloaded APK exceeds max allowed size ($maxBytes bytes)")
                        }
                        output.write(buf, 0, read)
                        val now = System.currentTimeMillis()
                        if (downloaded - lastReportedBytes >= 128 * 1024 || now - lastReportedMs >= 100L) {
                            lastReportedBytes = downloaded
                            lastReportedMs = now
                            onProgress(downloaded, contentLength)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, contentLength)
        }
    }

    private suspend fun <T> withConnectedStream(
        initialUrl: String,
        block: suspend (HttpURLConnection) -> T,
    ): T {
        var currentUrl = initialUrl
        var redirects = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!AppUpdatePolicy.isAllowedHttpsUrl(currentUrl, allowedHosts)) {
                throw IOException("Blocked update URL outside HTTPS allowlist: $currentUrl")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
            }
            try {
                val code = conn.responseCode
                if (code in REDIRECT_CODES) {
                    val location = conn.getHeaderField("Location")?.trim()
                        ?: throw IOException("Redirect ($code) missing Location header")
                    if (redirects >= MAX_REDIRECTS) {
                        throw IOException("Too many redirects while fetching update")
                    }
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    redirects += 1
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("Unexpected HTTP status $code")
                }
                return block(conn)
            } finally {
                conn.disconnect()
            }
        }
    }

    companion object {
        private const val MAX_REDIRECTS = 6
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

/**
 * Coordinates Android in-app update checks, bounded APK downloads into `cacheDir/updates/`,
 * three-layer verification (SHA-256 + package/versionCode + signing certificate match), and
 * Android 8+ installer handoff.
 */
class AppUpdateManager(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val currentVersionCode: Long,
    private val currentVersionName: String,
    private val manifestUrl: String = AppUpdatePolicy.DEFAULT_MANIFEST_URL,
    private val allowedHosts: Set<String> = AppUpdatePolicy.DEFAULT_ALLOWED_HOSTS,
    private val transport: UpdateHttpTransport = HttpsUpdateTransport(
        userAgent = "AskHuman-Android/$currentVersionName",
        allowedHosts = allowedHosts,
    ),
    private val verifyApk: (File, AppUpdateManifest) -> ApkVerifyResult = { file, manifest ->
        ApkSignatureVerifier.verifyDownloadedApk(
            context = appContext,
            apkFile = file,
            expectedSha256 = manifest.normalizedSha256,
            expectedVersionCode = manifest.versionCode,
            currentVersionCode = currentVersionCode,
        )
    },
    private val canRequestInstalls: () -> Boolean = { AppUpdateInstaller.canRequestPackageInstalls(appContext) },
    private val launchInstaller: (File) -> Boolean = { AppUpdateInstaller.launchInstall(appContext, it) },
    private val openUnknownSources: () -> Boolean = { AppUpdateInstaller.openUnknownSourcesSettings(appContext) },
    private val updatesDir: File = File(appContext.cacheDir, "updates"),
    private val deviceSdkInt: Int = Build.VERSION.SDK_INT,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onCheckCompleted: (checkedAtMs: Long) -> Unit = {},
    private val onUpdateDiscovered: (manifest: AppUpdateManifest, manual: Boolean) -> Unit = { _, _ -> },
) {
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val jobLock = Any()
    private var activeJob: Job? = null

    /**
     * Quietly checks for updates when enabled, online, not in Demo mode, and outside cooldown.
     */
    fun maybeAutoCheck(
        autoCheckEnabled: Boolean,
        isDemoMode: Boolean,
        isOnline: Boolean,
        lastCheckMs: Long,
        skippedVersionCode: Long?,
    ) {
        if (!AppUpdatePolicy.shouldAutoCheck(autoCheckEnabled, isDemoMode, isOnline, lastCheckMs, clockMs())) {
            return
        }
        val current = _state.value
        if (current is AppUpdateState.Checking ||
            current is AppUpdateState.Downloading ||
            current is AppUpdateState.Verifying ||
            current is AppUpdateState.ReadyToInstall ||
            current is AppUpdateState.PermissionRequired
        ) {
            return
        }
        checkForUpdates(manual = false, skippedVersionCode = skippedVersionCode)
    }

    /**
     * Checks `android-latest.json`. Manual checks ignore a previously skipped version and surface
     * network/manifest errors; quiet auto-checks fail silently back to [AppUpdateState.Idle].
     */
    fun checkForUpdates(
        manual: Boolean,
        skippedVersionCode: Long? = null,
    ) {
        synchronized(jobLock) {
            val current = _state.value
            if (current is AppUpdateState.Downloading || current is AppUpdateState.Verifying) {
                return
            }
            if (!manual && current is AppUpdateState.Checking) {
                return
            }
            activeJob?.cancel()
            _state.value = AppUpdateState.Checking(manual = manual)
            activeJob = scope.launch {
                val now = clockMs()
                val raw = try {
                    withContext(ioDispatcher) {
                        transport.fetchText(manifestUrl, AppUpdatePolicy.MAX_MANIFEST_BYTES)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    _state.value = if (manual) {
                        AppUpdateState.Failed(AppUpdateErrorKind.NETWORK)
                    } else {
                        AppUpdateState.Idle
                    }
                    return@launch
                }

                val manifest = AppUpdatePolicy.parseAndValidateManifest(raw, allowedHosts)
                if (manifest == null) {
                    _state.value = if (manual) {
                        AppUpdateState.Failed(AppUpdateErrorKind.INVALID_MANIFEST)
                    } else {
                        AppUpdateState.Idle
                    }
                    return@launch
                }

                onCheckCompleted(now)
                when (
                    val eval = AppUpdatePolicy.evaluateUpdate(
                        manifest = manifest,
                        currentVersionCode = currentVersionCode,
                        deviceSdkInt = deviceSdkInt,
                        skippedVersionCode = skippedVersionCode,
                        manual = manual,
                    )
                ) {
                    AppUpdateEvaluation.UpToDate -> {
                        cleanupUpdatesDir(keepFile = null)
                        _state.value = if (manual) AppUpdateState.UpToDate(now) else AppUpdateState.Idle
                    }
                    is AppUpdateEvaluation.Skipped -> {
                        _state.value = AppUpdateState.Idle
                    }
                    is AppUpdateEvaluation.IncompatibleSdk -> {
                        _state.value = if (manual) {
                            AppUpdateState.Failed(
                                kind = AppUpdateErrorKind.INCOMPATIBLE_SDK,
                                manifest = manifest,
                                requiredMinSdk = eval.requiredMinSdk,
                            )
                        } else {
                            AppUpdateState.Idle
                        }
                    }
                    is AppUpdateEvaluation.Available -> {
                        _state.value = AppUpdateState.Available(manifest)
                        onUpdateDiscovered(manifest, manual)
                    }
                }
            }
        }
    }

    /**
     * Downloads, verifies, and initiates installation for the currently available manifest.
     */
    fun downloadAndInstall() {
        val manifest = when (val current = _state.value) {
            is AppUpdateState.Available -> current.manifest
            is AppUpdateState.Failed -> current.manifest
            is AppUpdateState.ReadyToInstall -> {
                installVerifiedFile(current.manifest, File(current.apkPath))
                return
            }
            is AppUpdateState.PermissionRequired -> {
                installVerifiedFile(current.manifest, File(current.apkPath))
                return
            }
            else -> null
        } ?: return

        synchronized(jobLock) {
            activeJob?.cancel()
            activeJob = scope.launch {
                val targetFile = File(
                    updatesDir,
                    AppUpdatePolicy.safeApkFileName(manifest.versionName, manifest.versionCode),
                )
                val partFile = File(updatesDir, "${targetFile.name}.part")

                // Reuse an already-downloaded APK if it passes full SHA-256 + signature verification.
                val cachedValid = if (targetFile.isFile) {
                    _state.value = AppUpdateState.Verifying(manifest)
                    withContext(ioDispatcher) { verifyApk(targetFile, manifest) == ApkVerifyResult.Valid }
                } else {
                    false
                }

                if (!cachedValid) {
                    runCatching { targetFile.delete() }
                    runCatching { partFile.delete() }
                    _state.value = AppUpdateState.Downloading(
                        manifest = manifest,
                        downloadedBytes = 0L,
                        totalBytes = manifest.sizeBytes,
                    )
                    try {
                        withContext(ioDispatcher) {
                            transport.downloadToFile(
                                url = manifest.apkUrl,
                                destination = partFile,
                                maxBytes = AppUpdatePolicy.MAX_APK_BYTES,
                            ) { downloaded, total ->
                                _state.value = AppUpdateState.Downloading(
                                    manifest = manifest,
                                    downloadedBytes = downloaded,
                                    totalBytes = total ?: manifest.sizeBytes,
                                )
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        runCatching { partFile.delete() }
                        val latest = _state.value
                        if (latest is AppUpdateState.Downloading && latest.manifest == manifest) {
                            _state.value = AppUpdateState.Available(manifest)
                        }
                        throw cancelled
                    } catch (_: Throwable) {
                        runCatching { partFile.delete() }
                        _state.value = AppUpdateState.Failed(
                            kind = AppUpdateErrorKind.DOWNLOAD_FAILED,
                            manifest = manifest,
                        )
                        return@launch
                    }

                    _state.value = AppUpdateState.Verifying(manifest)
                    val verifyResult = withContext(ioDispatcher) {
                        verifyApk(partFile, manifest)
                    }
                    if (verifyResult != ApkVerifyResult.Valid) {
                        runCatching { partFile.delete() }
                        _state.value = AppUpdateState.Failed(
                            kind = when (verifyResult) {
                                ApkVerifyResult.ChecksumMismatch -> AppUpdateErrorKind.CHECKSUM_MISMATCH
                                ApkVerifyResult.SignatureMismatch -> AppUpdateErrorKind.SIGNATURE_MISMATCH
                                ApkVerifyResult.PackageMismatch -> AppUpdateErrorKind.PACKAGE_MISMATCH
                                ApkVerifyResult.Valid -> AppUpdateErrorKind.DOWNLOAD_FAILED
                            },
                            manifest = manifest,
                        )
                        return@launch
                    }

                    val promoted = withContext(ioDispatcher) {
                        runCatching {
                            if (targetFile.exists()) targetFile.delete()
                            partFile.renameTo(targetFile)
                        }.getOrDefault(false)
                    }
                    if (!promoted) {
                        runCatching { partFile.delete() }
                        _state.value = AppUpdateState.Failed(
                            kind = AppUpdateErrorKind.DOWNLOAD_FAILED,
                            manifest = manifest,
                        )
                        return@launch
                    }
                    cleanupUpdatesDir(keepFile = targetFile)
                }

                installVerifiedFile(manifest, targetFile)
            }
        }
    }

    /**
     * Cancels an active download and returns to [AppUpdateState.Available].
     */
    fun cancelDownload() {
        val current = _state.value
        if (current is AppUpdateState.Downloading) {
            synchronized(jobLock) {
                activeJob?.cancel()
                activeJob = null
            }
            _state.value = AppUpdateState.Available(current.manifest)
        }
    }

    /**
     * Launches the Android system installer for an already verified APK, or prompts for
     * `REQUEST_INSTALL_PACKAGES` permission if not yet granted.
     */
    fun installReadyApk() {
        when (val current = _state.value) {
            is AppUpdateState.ReadyToInstall -> installVerifiedFile(current.manifest, File(current.apkPath))
            is AppUpdateState.PermissionRequired -> installVerifiedFile(current.manifest, File(current.apkPath))
            else -> Unit
        }
    }

    /**
     * Opens the per-app "Install unknown apps" system settings screen.
     */
    fun openUnknownSourcesSettings() {
        openUnknownSources()
    }

    /**
     * Called from `MainActivity.onResume()` so returning from Android's unknown-sources permission
     * toggle immediately resumes the pending APK install without forcing another tap.
     */
    fun retryInstallIfPermitted() {
        val current = _state.value as? AppUpdateState.PermissionRequired ?: return
        if (canRequestInstalls()) {
            installVerifiedFile(current.manifest, File(current.apkPath))
        }
    }

    /**
     * Dismisses the currently surfaced update version back to [AppUpdateState.Idle].
     */
    fun dismissCurrentUpdate() {
        val current = _state.value
        if (current is AppUpdateState.Available || current is AppUpdateState.Failed) {
            _state.value = AppUpdateState.Idle
        }
    }

    private fun installVerifiedFile(manifest: AppUpdateManifest, apkFile: File) {
        if (!apkFile.isFile) {
            _state.value = AppUpdateState.Available(manifest)
            return
        }
        if (!canRequestInstalls()) {
            _state.value = AppUpdateState.PermissionRequired(manifest, apkFile.absolutePath)
            return
        }
        _state.value = AppUpdateState.ReadyToInstall(manifest, apkFile.absolutePath)
        val launched = launchInstaller(apkFile)
        if (!launched) {
            _state.value = AppUpdateState.Failed(
                kind = AppUpdateErrorKind.INSTALL_LAUNCH_FAILED,
                manifest = manifest,
            )
        }
    }

    private fun cleanupUpdatesDir(keepFile: File?) {
        runCatching {
            val files = updatesDir.listFiles() ?: return
            for (child in files) {
                if (keepFile != null && child.absolutePath == keepFile.absolutePath) continue
                child.delete()
            }
        }
    }
}
