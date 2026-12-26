package com.naituw.humaninloop.android.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.naituw.humaninloop.android.ExternalFileOpener
import java.io.File

/**
 * Standard Android 8+ (API 26+) APK installation helper using `REQUEST_INSTALL_PACKAGES` and
 * `FileProvider` `content://` URIs.
 */
object AppUpdateInstaller {
    const val APK_MIME_TYPE: String = "application/vnd.android.package-archive"

    fun canRequestPackageInstalls(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openUnknownSourcesSettings(context: Context): Boolean = runCatching {
        context.startActivity(unknownSourcesSettingsIntent(context))
        true
    }.getOrDefault(false)

    fun buildInstallIntent(
        context: Context,
        apkFile: File,
        authority: String = ExternalFileOpener.defaultAuthority(context),
    ): Intent {
        val contentUri = ExternalFileOpener.contentUriForFile(context, apkFile, authority)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(contentUri, APK_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun launchInstall(
        context: Context,
        apkFile: File,
        authority: String = ExternalFileOpener.defaultAuthority(context),
    ): Boolean {
        if (!apkFile.isFile) return false
        return runCatching {
            val intent = buildInstallIntent(context, apkFile, authority)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
