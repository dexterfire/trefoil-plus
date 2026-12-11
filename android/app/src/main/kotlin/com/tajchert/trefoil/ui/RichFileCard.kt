package com.tajchert.trefoil.ui

import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tajchert.trefoil.R
import com.tajchert.trefoil.core.model.HtmlRenderReference
import com.tajchert.trefoil.core.model.RemoteFileReference
import com.tajchert.trefoil.downloads.DownloadKey
import com.tajchert.trefoil.ui.htmlrender.HtmlRenderCard
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

@Composable
internal fun rememberPreviewRequest(reference: RemoteFileReference): MutableState<Boolean> {
    val ui = LocalFileDownloadUi.current
    return rememberSaveable(reference.identity, ui.environmentId, ui.threadId) { mutableStateOf(false) }
}

@Composable
internal fun PreviewButton(onClick: () -> Unit) {
    TextButton(onClick, enabled = LocalFileDownloadUi.current.canDownload) {
        Text(stringResource(R.string.chat_load_preview))
    }
}

internal enum class FilePreview { Html, Audio, Video }

internal fun RemoteFileReference.previewKind(): FilePreview? {
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
    if (mime == "text/html") return FilePreview.Html
    if (mime?.startsWith("audio/") == true) return FilePreview.Audio
    if (mime?.startsWith("video/") == true) return FilePreview.Video
    return when (fileName.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> FilePreview.Html
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus" -> FilePreview.Audio
        "mp4", "webm", "mkv", "mov", "m4v", "3gp" -> FilePreview.Video
        else -> null
    }
}

@Composable
internal fun RichFileCard(reference: RemoteFileReference) {
    val ui = LocalFileDownloadUi.current
    val kind = reference.previewKind()
    if (kind == null || ui.environmentId == null || ui.threadId == null ||
        (kind == FilePreview.Html && ui.htmlLoader == null) ||
        (kind != FilePreview.Html && ui.fetchMedia == null)
    ) {
        DownloadFileCard(reference)
        return
    }

    val request = rememberPreviewRequest(reference)
    DownloadFileCard(reference, preview = {
        when {
            !ui.preload && !request.value -> PreviewButton { request.value = true }
            kind == FilePreview.Html -> HtmlRenderCard(
                HtmlRenderReference(reference.identity, reference.fileName, 320),
                modifier = Modifier.padding(top = 8.dp),
                file = reference,
                requested = true,
            )
            else -> MediaAttachment(reference, video = kind == FilePreview.Video)
        }
    })
}

@Composable
private fun MediaAttachment(reference: RemoteFileReference, video: Boolean) {
    val ui = LocalFileDownloadUi.current
    val environment = ui.environmentId ?: return
    val thread = ui.threadId ?: return
    val fetch = ui.fetchMedia ?: return
    val context = LocalContext.current
    val saved = ui.downloads[DownloadKey(environment, thread, reference.identity)]?.completed
    var local by remember(reference.identity, environment, thread, saved) { mutableStateOf<Uri?>(null) }
    var failed by remember(reference.identity, environment, thread, saved) { mutableStateOf(false) }
    val canDownload by rememberUpdatedState(ui.canDownload)
    // Keep an already fetched preview available across connection blinks.
    LaunchedEffect(reference.identity, environment, thread, saved) {
        if (saved != null) return@LaunchedEffect
        snapshotFlow { canDownload }.collect { connected ->
            if (!connected || local != null || failed) return@collect
            var temp: File? = null
            try {
                withContext(Dispatchers.IO) {
                    val file = File.createTempFile("chat-preview-", ".media", context.cacheDir)
                    temp = file
                    fetch(reference, environment, thread, file)
                }
                local = Uri.fromFile(checkNotNull(temp))
                awaitCancellation()
            } catch (_: IOException) {
                failed = canDownload
            } finally {
                temp?.delete()
            }
        }
    }
    val uri = saved?.uri ?: local
    when {
        failed -> Text(stringResource(R.string.chat_preview_unavailable))
        uri != null -> key(uri) {
            if (video) InlineVideo(uri) { failed = true }
            else InlineAudio(uri) { failed = true }
        }
        ui.canDownload -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        else -> Text(stringResource(R.string.chat_preview_unavailable))
    }
}

@Composable
private fun InlineVideo(uri: Uri, onError: () -> Unit) {
    var view by remember { mutableStateOf<VideoView?>(null) }
    PauseOnStop { view?.pause() }
    AndroidView(
        factory = { context ->
            VideoView(context).also {
                view = it
                it.setMediaController(MediaController(context))
                it.setOnErrorListener { _, _, _ -> onError(); true }
                it.setOnPreparedListener { _ -> it.seekTo(1) }
                it.setVideoURI(uri)
            }
        },
        onRelease = { it.stopPlayback(); view = null },
        modifier = Modifier.fillMaxWidth().height(220.dp).padding(top = 8.dp),
    )
}

@Composable
private fun InlineAudio(uri: Uri, onError: () -> Unit) {
    val context = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(uri) {
        val media = MediaPlayer()
        media.setOnPreparedListener { player = it }
        media.setOnCompletionListener { playing = false }
        media.setOnErrorListener { _, _, _ -> onError(); true }
        try {
            media.setDataSource(context, uri)
            media.prepareAsync()
        } catch (_: IOException) {
            onError()
        } catch (_: SecurityException) {
            onError()
        }
        onDispose { media.release() }
    }
    PauseOnStop {
        if (playing) player?.pause()
        playing = false
    }
    FilledTonalButton(
        enabled = player != null,
        onClick = {
            player?.let {
                if (playing) it.pause() else it.start()
                playing = !playing
            }
        },
    ) { Text(stringResource(if (playing) R.string.chat_media_pause else R.string.chat_media_play)) }
}

@Composable
private fun PauseOnStop(pause: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentPause by rememberUpdatedState(pause)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) currentPause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
