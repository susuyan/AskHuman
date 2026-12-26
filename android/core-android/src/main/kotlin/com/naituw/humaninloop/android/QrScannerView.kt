package com.naituw.humaninloop.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.view.ScaleGestureDetector
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors

/**
 * Pure-Java ZXing QR code decoder working across both GMS and AOSP/non-GMS devices.
 */
object QrCodeDecoder {
    private val decodeHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    fun isPairingPayload(raw: String): Boolean = raw.trim().startsWith("ahpair1.")

    /**
     * Decodes a QR code from an NV21/YUV_420_888 Y-plane buffer (row stride already stripped to [width]).
     */
    fun decodeYuv(
        yPlane: ByteArray,
        width: Int,
        height: Int,
    ): String? {
        if (width <= 0 || height <= 0 || yPlane.size < width * height) return null
        val source = PlanarYUVLuminanceSource(
            yPlane,
            width,
            height,
            0,
            0,
            width,
            height,
            false,
        )
        return decodeLuminance(source)
    }

    /**
     * Decodes a QR code from an Android [Bitmap] (for example, a screenshot chosen from the gallery).
     */
    fun decodeBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return decodeLuminance(RGBLuminanceSource(width, height, pixels))
    }

    internal fun decodeImageProxy(image: ImageProxy): String? {
        val yPlane = image.planes.firstOrNull() ?: return null
        val width = image.width
        val height = image.height
        val rowStride = yPlane.rowStride
        val buffer = yPlane.buffer
        val tight = ByteArray(width * height)
        if (rowStride == width) {
            buffer.get(tight, 0, tight.size)
        } else {
            val row = ByteArray(rowStride)
            for (r in 0 until height) {
                val remaining = buffer.remaining()
                val toRead = minOf(rowStride, remaining)
                if (toRead <= 0) break
                buffer.get(row, 0, toRead)
                System.arraycopy(row, 0, tight, r * width, minOf(width, toRead))
            }
        }
        return decodeYuv(tight, width, height)
    }

    private fun decodeLuminance(source: LuminanceSource): String? {
        val reader = MultiFormatReader().apply { setHints(decodeHints) }
        val normal = runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))) }.getOrNull()
        if (normal != null) return normal.text
        reader.reset()
        // Retry with inverted luminance for light-on-dark QR codes displayed on dark-mode screens.
        val inverted = runCatching {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source.invert())))
        }.getOrNull()
        return inverted?.text
    }
}

/**
 * Checks whether the device advertises a rear camera suitable for QR pairing.
 */
fun Context.hasRearCamera(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA)

/**
 * Live CameraX + ZXing QR scanner composable with pinch-to-zoom, torch toggle, viewfinder overlay,
 * runtime CAMERA permission handling, and debounced scanning.
 */
@Composable
fun QrScannerView(
    onCodeScanned: (String) -> Unit,
    modifier: Modifier = Modifier,
    acceptPredicate: (String) -> Boolean = { true },
    onNonMatchingCode: ((String) -> Unit)? = null,
    onPickImageRequested: (() -> Unit)? = null,
    guidanceText: String = stringResource(R.string.qr_guidance_default),
    permissionTitle: String = stringResource(R.string.qr_permission_title),
    permissionBody: String = stringResource(R.string.qr_permission_body),
    grantButtonLabel: String = stringResource(R.string.qr_allow_camera),
    settingsButtonLabel: String = stringResource(R.string.qr_open_settings),
    debounceMs: Long = 1_500L,
    onCameraUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    if (!hasPermission) {
        QrCameraPermissionPlaceholder(
            title = permissionTitle,
            body = permissionBody,
            grantButtonLabel = grantButtonLabel,
            settingsButtonLabel = settingsButtonLabel,
            onRequestPermission = { launcher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            },
            onPickImageRequested = onPickImageRequested,
            modifier = modifier,
        )
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var lastAcceptedAt by remember { mutableLongStateOf(0L) }
    var lastAcceptedValue by remember { mutableStateOf<String?>(null) }
    var lastRejectedAt by remember { mutableLongStateOf(0L) }

    var unbind by remember { mutableStateOf<(() -> Unit)?>(null) }
    DisposableEffect(analysisExecutor) {
        onDispose {
            unbind?.invoke()
            analysisExecutor.shutdown()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }

                val scaleDetector = ScaleGestureDetector(
                    ctx,
                    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScale(detector: ScaleGestureDetector): Boolean {
                            val camera = boundCamera ?: return false
                            val state = camera.cameraInfo.zoomState.value ?: return false
                            val next = (state.zoomRatio * detector.scaleFactor)
                                .coerceIn(state.minZoomRatio, state.maxZoomRatio)
                            camera.cameraControl.setZoomRatio(next)
                            return true
                        }
                    },
                )
                previewView.setOnTouchListener { view, event ->
                    scaleDetector.onTouchEvent(event)
                    if (event.action == android.view.MotionEvent.ACTION_UP) {
                        view.performClick()
                    }
                    true
                }

                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener(
                    {
                        if (analysisExecutor.isShutdown) return@addListener
                        val provider = try {
                            providerFuture.get().also { check(it.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) }
                        } catch (error: Exception) {
                            onCameraUnavailable()
                            return@addListener
                        }
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { useCase ->
                                useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                                    try {
                                        val decoded = QrCodeDecoder.decodeImageProxy(imageProxy)
                                        if (decoded != null) {
                                            val now = System.currentTimeMillis()
                                            if (acceptPredicate(decoded)) {
                                                val duplicate = decoded == lastAcceptedValue &&
                                                    (now - lastAcceptedAt) < debounceMs
                                                if (!duplicate) {
                                                    lastAcceptedValue = decoded
                                                    lastAcceptedAt = now
                                                    ContextCompat.getMainExecutor(ctx).execute {
                                                        if (!analysisExecutor.isShutdown) onCodeScanned(decoded)
                                                    }
                                                }
                                            } else if (onNonMatchingCode != null && (now - lastRejectedAt) >= debounceMs) {
                                                lastRejectedAt = now
                                                ContextCompat.getMainExecutor(ctx).execute {
                                                    if (!analysisExecutor.isShutdown) onNonMatchingCode(decoded)
                                                }
                                            }
                                        }
                                    } finally {
                                        imageProxy.close()
                                    }
                                }
                            }

                        runCatching {
                            val camera = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                            unbind = { provider.unbind(preview, analysis) }
                            boundCamera = camera
                            hasFlash = camera.cameraInfo.hasFlashUnit()
                        }.onFailure { onCameraUnavailable() }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )

                previewView
            },
        )

        QrViewfinderOverlay(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = guidanceText,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasFlash) {
                    IconButton(
                        onClick = {
                            val next = !torchEnabled
                            torchEnabled = next
                            boundCamera?.cameraControl?.enableTorch(next)
                        },
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.62f), CircleShape),
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                            contentDescription = stringResource(
                                if (torchEnabled) R.string.qr_torch_off_cd else R.string.qr_torch_on_cd,
                            ),
                            tint = Color.White,
                        )
                    }
                }
                if (onPickImageRequested != null) {
                    IconButton(
                        onClick = onPickImageRequested,
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.62f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = stringResource(R.string.qr_choose_image_gallery_cd),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QrViewfinderOverlay(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        val side = minOf(size.width, size.height) * 0.66f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f - size.height * 0.05f
        val cornerRadius = 20.dp.toPx()

        drawRect(color = Color.Black.copy(alpha = 0.54f))
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(side, side),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            blendMode = BlendMode.Clear,
        )

        val rect = Rect(left, top, left + side, top + side)
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        val bracket = 28.dp.toPx()
        val color = Color.White

        // Top-left bracket
        drawLine(color, Offset(rect.left, rect.top + bracket), Offset(rect.left, rect.top + cornerRadius), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(rect.left + cornerRadius, rect.top), Offset(rect.left + bracket, rect.top), stroke.width, StrokeCap.Round)
        // Top-right bracket
        drawLine(color, Offset(rect.right - bracket, rect.top), Offset(rect.right - cornerRadius, rect.top), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(rect.right, rect.top + cornerRadius), Offset(rect.right, rect.top + bracket), stroke.width, StrokeCap.Round)
        // Bottom-left bracket
        drawLine(color, Offset(rect.left, rect.bottom - bracket), Offset(rect.left, rect.bottom - cornerRadius), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(rect.left + cornerRadius, rect.bottom), Offset(rect.left + bracket, rect.bottom), stroke.width, StrokeCap.Round)
        // Bottom-right bracket
        drawLine(color, Offset(rect.right - bracket, rect.bottom), Offset(rect.right - cornerRadius, rect.bottom), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(rect.right, rect.bottom - cornerRadius), Offset(rect.right, rect.bottom - bracket), stroke.width, StrokeCap.Round)
    }
}

@Composable
private fun QrCameraPermissionPlaceholder(
    title: String,
    body: String,
    grantButtonLabel: String,
    settingsButtonLabel: String,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickImageRequested: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(onClick = onRequestPermission) {
            Text(grantButtonLabel)
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenSettings) {
            Text(settingsButtonLabel)
        }
        if (onPickImageRequested != null) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onPickImageRequested) {
                Text(stringResource(R.string.qr_choose_image))
            }
        }
    }
}
