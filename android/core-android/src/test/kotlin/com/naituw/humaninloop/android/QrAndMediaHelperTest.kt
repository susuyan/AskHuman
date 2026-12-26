package com.naituw.humaninloop.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QrAndMediaHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun zxingDecodesPairingQrFromNormalInvertedBitmapAndYuv() {
        val payload = "ahpair1.eyJ2IjoxLCJtIjoibWFjMTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMiJ9"
        assertTrue(QrCodeDecoder.isPairingPayload(payload))
        assertFalse(QrCodeDecoder.isPairingPayload("https://example.com"))

        val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, 256, 256)
        val width = matrix.width
        val height = matrix.height

        // 1. Standard black-on-white Bitmap
        val normalBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // 2. Dark-mode white-on-black Bitmap
        val invertedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // 3. Y-plane luminance bytes (as delivered by CameraX ImageAnalysis)
        val yPlane = ByteArray(width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val black = matrix[x, y]
                normalBitmap.setPixel(x, y, if (black) Color.BLACK else Color.WHITE)
                invertedBitmap.setPixel(x, y, if (black) Color.WHITE else Color.BLACK)
                yPlane[y * width + x] = if (black) 0x10.toByte() else 0xF0.toByte()
            }
        }

        assertEquals(payload, QrCodeDecoder.decodeBitmap(normalBitmap))
        assertEquals(payload, QrCodeDecoder.decodeBitmap(invertedBitmap))
        assertEquals(payload, QrCodeDecoder.decodeYuv(yPlane, width, height))

        normalBitmap.recycle()
        invertedBitmap.recycle()
    }

    @Test
    fun imageDownscalerCapsLongestEdgeFlattensAlphaAndOutputsValidJpeg() {
        // Oversized 3000x1500 PNG with transparency -> must cap to 2048x1024 JPEG.
        val huge = Bitmap.createBitmap(3000, 1500, Bitmap.Config.ARGB_8888)
        huge.eraseColor(Color.TRANSPARENT)
        huge.setPixel(1500, 750, Color.BLUE)
        val pngBytes = ByteArrayOutputStream().also { huge.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        huge.recycle()

        val downscaled = ImageDownscaler.toJpeg(pngBytes, maxEdge = 2048, quality = 82)
        assertNotNull(downscaled)
        downscaled!!
        assertEquals(2048, downscaled.width)
        assertEquals(1024, downscaled.height)
        assertTrue("expected JPEG SOI header", downscaled.data.size > 2 && downscaled.data[0] == 0xFF.toByte() && downscaled.data[1] == 0xD8.toByte())

        // Verify transparent corner was flattened onto white (RGB close to 255).
        val decoded = BitmapFactory.decodeByteArray(downscaled.data, 0, downscaled.data.size)
        assertNotNull(decoded)
        val corner = decoded.getPixel(0, 0)
        assertTrue(
            "expected flattened white red channel, got argb=0x${Integer.toHexString(corner)}",
            Color.red(corner) >= 245,
        )
        assertTrue(
            "expected flattened white green channel, got argb=0x${Integer.toHexString(corner)}",
            Color.green(corner) >= 245,
        )
        assertTrue(
            "expected flattened white blue channel, got argb=0x${Integer.toHexString(corner)}",
            Color.blue(corner) >= 245,
        )
        decoded.recycle()

        // Small bitmap must not be upscaled.
        val small = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val smallPng = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        small.recycle()
        val kept = ImageDownscaler.toJpeg(smallPng, maxEdge = 2048, quality = 82)!!
        assertEquals(400, kept.width)
        assertEquals(300, kept.height)

        // Thumbnail stays within 24 KiB and 320px.
        val thumb = ImageDownscaler.toThumbnailJpeg(pngBytes)
        assertNotNull(thumb)
        assertTrue(thumb!!.width <= 320 && thumb.height <= 320)
        assertTrue(thumb.data.size <= MediaAttachmentLimits.MAX_THUMB_BYTES)

        assertNull(ImageDownscaler.toJpeg(ByteArray(0)))
        assertNull(ImageDownscaler.toJpeg("not-an-image".encodeToByteArray()))
    }

    @Test
    fun mediaAttachmentHelperHashesSanitizesAndEnforcesByteCaps() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            MediaAttachmentHelper.sha256Hex("abc".encodeToByteArray()),
        )
        assertEquals("report.pdf", MediaAttachmentHelper.sanitizeFilename("../../dir/report.pdf"))
        assertEquals("attachment", MediaAttachmentHelper.sanitizeFilename(".."))
        assertEquals("attachment", MediaAttachmentHelper.sanitizeFilename("   "))

        val context = RuntimeEnvironment.getApplication()
        val file = File(tempFolder.root, "sample.txt").apply { writeBytes(ByteArray(64) { 0x41 }) }
        val uri = Uri.fromFile(file)

        val ok = MediaAttachmentHelper.readBoundedFile(context, uri, maxBytes = 128)
        assertTrue(ok is MediaReadResult.Success)
        assertEquals(64, (ok as MediaReadResult.Success).attachment.data.size)

        val tooBig = MediaAttachmentHelper.readBoundedFile(context, uri, maxBytes = 32)
        assertTrue(tooBig is MediaReadResult.TooLarge)
        assertEquals(32, (tooBig as MediaReadResult.TooLarge).limitBytes)
    }
}
