package com.naituw.humaninloop.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import android.view.View
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared media and attachment limits aligned with wire-v1 (`PreviewLimits` / `Wire.swift`).
 */
object MediaAttachmentLimits {
    const val MAX_ASSET_BYTES: Int = 10 * 1024 * 1024 // 10 MiB
    const val MAX_IMAGE_EDGE: Int = 2048
    const val DEFAULT_JPEG_QUALITY: Int = 82
    const val MAX_THUMB_BYTES: Int = 24 * 1024 // 24 KiB
    const val MAX_THUMB_EDGE: Int = 320
}

/**
 * Prepared attachment ready for upload or preview.
 */
data class PreparedAttachment(
    val name: String,
    val mimeType: String,
    val data: ByteArray,
    val sha256Hex: String,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val compressed: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedAttachment) return false
        return name == other.name &&
            mimeType == other.mimeType &&
            data.contentEquals(other.data) &&
            sha256Hex == other.sha256Hex &&
            width == other.width &&
            height == other.height &&
            durationMs == other.durationMs &&
            compressed == other.compressed
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + sha256Hex.hashCode()
        result = 31 * result + (width ?: 0)
        result = 31 * result + (height ?: 0)
        result = 31 * result + (durationMs?.hashCode() ?: 0)
        result = 31 * result + compressed.hashCode()
        return result
    }
}

sealed interface MediaReadResult {
    data class Success(val attachment: PreparedAttachment) : MediaReadResult
    data class TooLarge(val limitBytes: Int, val observedBytes: Long) : MediaReadResult
    data class Unreadable(val reason: String) : MediaReadResult
}

/**
 * Downscaled JPEG output matching iOS `ImageDownscaler.Output`.
 */
data class DownscaledImage(
    val data: ByteArray,
    val width: Int,
    val height: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DownscaledImage) return false
        return width == other.width && height == other.height && data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = data.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        return result
    }
}

/**
 * Turns a photo or screenshot into a normalized reply JPEG: EXIF orientation applied, longest edge
 * capped to [maxEdge] (default 2048px), alpha flattened onto white, JPEG quality 0.82.
 */
object ImageDownscaler {

    fun toJpeg(
        sourceBytes: ByteArray,
        maxEdge: Int = MediaAttachmentLimits.MAX_IMAGE_EDGE,
        quality: Int = MediaAttachmentLimits.DEFAULT_JPEG_QUALITY,
    ): DownscaledImage? {
        if (sourceBytes.isEmpty() || maxEdge <= 0) return null
        val clampedQuality = quality.coerceIn(1, 100)

        val orientation = readExifOrientation(sourceBytes)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, decodeOptions)
            ?: return null

        val oriented = applyExifOrientation(decoded, orientation)
        if (oriented !== decoded) decoded.recycle()

        val scaled = scaleDownIfNeeded(oriented, maxEdge)
        if (scaled !== oriented) oriented.recycle()

        val flattened = flattenAlphaOnWhite(scaled)
        if (flattened !== scaled) scaled.recycle()

        val width = flattened.width
        val height = flattened.height
        val output = ByteArrayOutputStream()
        val encoded = flattened.compress(Bitmap.CompressFormat.JPEG, clampedQuality, output)
        flattened.recycle()
        if (!encoded) return null

        return DownscaledImage(
            data = output.toByteArray(),
            width = width,
            height = height,
        )
    }

    /**
     * Produces a compact JPEG thumbnail bounded by both [maxEdge] and [maxBytes].
     */
    fun toThumbnailJpeg(
        sourceBytes: ByteArray,
        maxEdge: Int = MediaAttachmentLimits.MAX_THUMB_EDGE,
        maxBytes: Int = MediaAttachmentLimits.MAX_THUMB_BYTES,
    ): DownscaledImage? {
        for (quality in intArrayOf(75, 60, 45, 30)) {
            val candidate = toJpeg(sourceBytes, maxEdge = maxEdge, quality = quality) ?: return null
            if (candidate.data.size <= maxBytes || quality == 30) {
                return candidate
            }
        }
        return null
    }

    internal fun computeInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        var longest = max(width, height)
        while (longest / 2 >= maxEdge) {
            sample *= 2
            longest /= 2
        }
        return sample
    }

    private fun readExifOrientation(bytes: ByteArray): Int = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun flattenAlphaOnWhite(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha() && bitmap.config == Bitmap.Config.RGB_565) return bitmap
        val opaque = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        opaque.eraseColor(Color.WHITE)
        val canvas = Canvas(opaque)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        opaque.setHasAlpha(false)
        return opaque
    }
}

/**
 * Inspected video metadata before deciding whether an attachment fits the 10 MiB wire budget.
 */
data class VideoMetadata(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val bitrateBps: Long,
    val mimeType: String,
    val hasVideoTrack: Boolean,
)

sealed interface VideoPreparationResult {
    data class Ready(val attachment: PreparedAttachment) : VideoPreparationResult
    data class ExceedsBudget(
        val sizeBytes: Long,
        val limitBytes: Int,
        val metadata: VideoMetadata?,
    ) : VideoPreparationResult

    data class Unreadable(val reason: String) : VideoPreparationResult
}

/**
 * Safe ContentResolver attachment reader, video budget inspector, and SHA-256 helper.
 */
object MediaAttachmentHelper {

    fun prepareReplyAttachment(context: Context, uri: Uri, visual: Boolean): MediaReadResult {
        val name = resolveDisplayName(context, uri)
        val mime = resolveMimeType(context, uri, name)
        return when {
            mime.startsWith("video/", ignoreCase = true) -> when (val video = prepareVideoAttachment(context, uri)) {
                is VideoPreparationResult.Ready -> MediaReadResult.Success(video.attachment)
                is VideoPreparationResult.ExceedsBudget -> MediaReadResult.TooLarge(video.limitBytes, video.sizeBytes)
                is VideoPreparationResult.Unreadable -> MediaReadResult.Unreadable(video.reason)
            }
            visual || mime.startsWith("image/", ignoreCase = true) -> prepareImageAttachment(context, uri)
            else -> readBoundedFile(context, uri)
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val chars = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    fun sanitizeFilename(raw: String?, fallback: String = "attachment"): String {
        val base = raw
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            ?.replace(Regex("[\\u0000-\\u001F]"), "")
            .orEmpty()
        return if (base.isEmpty() || base == "." || base == "..") fallback else base
    }

    fun resolveDisplayName(context: Context, uri: Uri, fallback: String = "attachment"): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
        return sanitizeFilename(queried ?: uri.lastPathSegment, fallback)
    }

    fun resolveSizeBytes(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()

    fun resolveMimeType(context: Context, uri: Uri, fileName: String): String {
        val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!resolverMime.isNullOrBlank() && resolverMime != "application/octet-stream") {
            return resolverMime
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        return resolverMime ?: "application/octet-stream"
    }

    /**
     * Streams at most [maxBytes] from [uri] (aborting immediately at `maxBytes + 1` to avoid OOM).
     */
    fun readBoundedFile(
        context: Context,
        uri: Uri,
        maxBytes: Int = MediaAttachmentLimits.MAX_ASSET_BYTES,
    ): MediaReadResult {
        val name = resolveDisplayName(context, uri)
        val mime = resolveMimeType(context, uri, name)
        val reportedSize = resolveSizeBytes(context, uri)
        if (reportedSize != null && reportedSize > maxBytes.toLong()) {
            return MediaReadResult.TooLarge(limitBytes = maxBytes, observedBytes = reportedSize)
        }

        val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: return MediaReadResult.Unreadable("could not open content stream")

        return try {
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes.toLong()) {
                        return MediaReadResult.TooLarge(limitBytes = maxBytes, observedBytes = total)
                    }
                    out.write(buf, 0, read)
                }
                val bytes = out.toByteArray()
                if (bytes.isEmpty()) {
                    return MediaReadResult.Unreadable("file is empty")
                }
                MediaReadResult.Success(
                    PreparedAttachment(
                        name = name,
                        mimeType = mime,
                        data = bytes,
                        sha256Hex = sha256Hex(bytes),
                    ),
                )
            }
        } catch (err: Throwable) {
            MediaReadResult.Unreadable(err.message ?: "failed to read attachment")
        }
    }

    /**
     * Reads an image URI and normalizes it into a <=2048px JPEG (quality 0.82) bounded by [maxBytes].
     */
    fun prepareImageAttachment(
        context: Context,
        uri: Uri,
        maxEdge: Int = MediaAttachmentLimits.MAX_IMAGE_EDGE,
        quality: Int = MediaAttachmentLimits.DEFAULT_JPEG_QUALITY,
        maxBytes: Int = MediaAttachmentLimits.MAX_ASSET_BYTES,
    ): MediaReadResult {
        // Allow larger raw input (up to 40 MiB) before downscaling into the <=10 MiB JPEG output.
        val raw = when (val res = readBoundedFile(context, uri, maxBytes = maxBytes * 4)) {
            is MediaReadResult.Success -> res.attachment
            is MediaReadResult.TooLarge -> return res
            is MediaReadResult.Unreadable -> return res
        }
        val downscaled = ImageDownscaler.toJpeg(raw.data, maxEdge = maxEdge, quality = quality)
            ?: return MediaReadResult.Unreadable("could not decode image")
        if (downscaled.data.size > maxBytes) {
            return MediaReadResult.TooLarge(limitBytes = maxBytes, observedBytes = downscaled.data.size.toLong())
        }
        val base = raw.name.substringBeforeLast('.', raw.name).ifBlank { "photo" }
        return MediaReadResult.Success(
            PreparedAttachment(
                name = "$base.jpg",
                mimeType = "image/jpeg",
                data = downscaled.data,
                sha256Hex = sha256Hex(downscaled.data),
                width = downscaled.width,
                height = downscaled.height,
                compressed = true,
            ),
        )
    }

    /**
     * Inspects a video URI using [MediaMetadataRetriever] without silently clipping or truncating.
     */
    fun inspectVideo(context: Context, uri: Uri): VideoMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: "video/mp4"
            VideoMetadata(
                durationMs = durationMs,
                width = width,
                height = height,
                bitrateBps = bitrate,
                mimeType = mime,
                hasVideoTrack = hasVideo,
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Validates a video against the 10 MiB wire budget; returns [VideoPreparationResult.ExceedsBudget]
     * with metadata when the file exceeds [maxBytes] (never silently trims video duration).
     */
    fun prepareVideoAttachment(
        context: Context,
        uri: Uri,
        maxBytes: Int = MediaAttachmentLimits.MAX_ASSET_BYTES,
    ): VideoPreparationResult {
        val metadata = inspectVideo(context, uri)
        val reportedSize = resolveSizeBytes(context, uri)
        if (reportedSize != null && reportedSize > maxBytes.toLong()) {
            return VideoPreparationResult.ExceedsBudget(
                sizeBytes = reportedSize,
                limitBytes = maxBytes,
                metadata = metadata,
            )
        }
        return when (val read = readBoundedFile(context, uri, maxBytes = maxBytes)) {
            is MediaReadResult.TooLarge -> VideoPreparationResult.ExceedsBudget(
                sizeBytes = read.observedBytes,
                limitBytes = maxBytes,
                metadata = metadata,
            )
            is MediaReadResult.Unreadable -> VideoPreparationResult.Unreadable(read.reason)
            is MediaReadResult.Success -> {
                val base = read.attachment
                VideoPreparationResult.Ready(
                    base.copy(
                        width = metadata?.width?.takeIf { it > 0 },
                        height = metadata?.height?.takeIf { it > 0 },
                        durationMs = metadata?.durationMs?.takeIf { it > 0L },
                    ),
                )
            }
        }
    }
}

/**
 * Safe external file viewer & share launcher using [FileProvider] (`content://` URIs only).
 *
 * Security invariant: never exposes `file://` URIs and strictly refuses `askhuman://` links.
 */
object ExternalFileOpener {
    private const val SHARE_SUBDIR = "shared_attachments"

    fun defaultAuthority(context: Context): String = "${context.packageName}.fileprovider"

    /**
     * Returns false for internal `askhuman://` URIs or unsafe schemes (`file://`, `javascript:`).
     */
    fun isAllowedExternalUrl(rawUrl: String): Boolean {
        val scheme = runCatching { Uri.parse(rawUrl).scheme?.lowercase() }.getOrNull() ?: return false
        if (scheme == "askhuman" || scheme == "file" || scheme == "javascript" || scheme == "data") {
            return false
        }
        return scheme == "https" || scheme == "http" || scheme == "mailto" || scheme == "tel"
    }

    fun openExternalUrl(context: Context, rawUrl: String): Boolean {
        if (!isAllowedExternalUrl(rawUrl)) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun stageForSharing(
        context: Context,
        fileName: String,
        bytes: ByteArray,
    ): File {
        val dir = File(context.cacheDir, SHARE_SUBDIR).apply { mkdirs() }
        val safeName = MediaAttachmentHelper.sanitizeFilename(fileName)
        val out = File(dir, safeName)
        out.writeBytes(bytes)
        return out
    }

    fun contentUriForFile(
        context: Context,
        file: File,
        authority: String = defaultAuthority(context),
    ): Uri = FileProvider.getUriForFile(context, authority, file)

    fun openFileWithSystemViewer(
        context: Context,
        file: File,
        mimeType: String,
        authority: String = defaultAuthority(context),
    ): Boolean {
        val contentUri = runCatching { contentUriForFile(context, file, authority) }.getOrNull()
            ?: return false
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(contentUri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun shareFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String = "Share attachment",
        authority: String = defaultAuthority(context),
    ): Boolean {
        val contentUri = runCatching { contentUriForFile(context, file, authority) }.getOrNull()
            ?: return false
        val sendIntent = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, contentUri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(sendIntent, chooserTitle)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun shareText(
        context: Context,
        text: String,
        chooserTitle: String = "Share",
    ): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
        val chooser = Intent.createChooser(sendIntent, chooserTitle)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}

/**
 * Clipboard read/write helpers for code blocks, session IDs, workspace paths, and pairing codes.
 */
object ClipboardHelper {
    fun copyText(context: Context, text: String, label: String = "AskHuman"): Boolean {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
        return true
    }

    fun readPlainText(context: Context): String? {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }
}

/**
 * Tactile feedback helpers mapped cleanly across Android API 26..36.
 */
object AppHaptics {
    fun selection(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun lightTap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirm(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    fun reject(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }
}
