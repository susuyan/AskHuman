package com.naituw.humaninloop.feature.agents

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naituw.humaninloop.android.ExternalFileOpener
import com.naituw.humaninloop.android.MediaAttachmentHelper
import com.naituw.humaninloop.android.MediaAttachmentLimits
import com.naituw.humaninloop.android.MediaReadResult
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.protocol.Wire
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DraftSaveWarning(editor: AgentDraftSession) {
    val failed by editor.saveFailed.collectAsStateWithLifecycle()
    if (failed) {
        TextButton(onClick = editor::retrySave) {
            Text(stringResource(R.string.agents_retry_draft_save))
        }
    }
}

internal class AgentAttachmentPicker(
    val preparing: Boolean,
    val enabled: Boolean,
    val photo: () -> Unit,
    val camera: () -> Unit,
    val file: () -> Unit,
)

@Composable
internal fun rememberAgentAttachmentPicker(
    editor: AgentDraftSession,
    locked: Boolean,
    onError: (String) -> Unit,
): AgentAttachmentPicker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember(editor) { mutableStateOf(false) }
    var pendingCameraFile by rememberSaveable { mutableStateOf<File?>(null) }
    val tooLarge = stringResource(R.string.agents_attachment_too_large)
    val unreadable = stringResource(R.string.agents_attachment_unreadable)
    val enabled = !locked && !preparing && editor.attachments.size < Wire.MAX_REPLY_ATTACHMENTS

    fun prepare(uri: Uri?, photo: Boolean, cleanupFile: File? = null) {
        if (uri == null || !enabled || preparing) {
            cleanupFile?.delete()
            return
        }
        preparing = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (photo) MediaAttachmentHelper.prepareImageAttachment(context, uri)
                    else MediaAttachmentHelper.readBoundedFile(context, uri, MediaAttachmentLimits.MAX_ASSET_BYTES)
                }
                when (result) {
                    is MediaReadResult.Success -> with(result.attachment) {
                        editor.addAttachment(UploadSource(name, mimeType, data, photo || mimeType.startsWith("image/")))
                    }
                    is MediaReadResult.TooLarge -> onError(tooLarge)
                    is MediaReadResult.Unreadable -> onError(result.reason)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                onError(error.message ?: unreadable)
            } finally {
                cleanupFile?.delete()
                preparing = false
            }
        }
    }

    val images = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { prepare(it, true) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (captured && file != null) {
            prepare(ExternalFileOpener.contentUriForFile(context, file), photo = true, cleanupFile = file)
        } else {
            file?.delete()
        }
    }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { prepare(it, false) }
    return AgentAttachmentPicker(
        preparing = preparing,
        enabled = enabled,
        photo = { images.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        camera = {
            val capture = runCatching {
                val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
                val file = File(dir, "photo_${UUID.randomUUID()}.jpg")
                file to ExternalFileOpener.contentUriForFile(context, file)
            }.getOrNull()
            if (capture == null) {
                onError(unreadable)
            } else {
                pendingCameraFile = capture.first
                runCatching {
                    cameraLauncher.launch(capture.second)
                }.onFailure {
                    pendingCameraFile = null
                    capture.first.delete()
                    onError(unreadable)
                }
            }
        },
        file = { documents.launch(arrayOf("*/*")) },
    )
}
