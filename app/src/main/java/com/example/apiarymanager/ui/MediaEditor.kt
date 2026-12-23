package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.apiarymanager.data.*
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun MediaEditor(
    folder: String, items: List<MediaAttachment>, saving: Boolean,
    change: (List<MediaAttachment>) -> Unit, onBusy: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val files = remember { MediaFiles(context.filesDir) }
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<AudioNote?>(null) }
    var started by remember { mutableLongStateOf(0) }
    val enabled = !saving && !loading && recording == null

    fun attach(read: suspend () -> List<MediaAttachment>) {
        loading = true
        onBusy(true)
        message = null
        scope.launch {
            try {
                change(items + withContext(Dispatchers.IO) { read() })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = R.string.attachment_error
            } finally {
                loading = false
                onBusy(false)
            }
        }
    }

    fun pick(uris: List<Uri>, kind: MediaKind) {
        if (uris.isEmpty()) return
        attach {
            val imported = mutableListOf<MediaAttachment>()
            try {
                uris.forEach { imported += files.copy(context, it, folder, kind) }
                imported
            } catch (error: Throwable) {
                imported.forEach { files.resolve(it, folder).delete() }
                throw error
            }
        }
    }

    fun captured(file: File, kind: MediaKind) = attach {
        try {
            listOf(files.inspect(file, kind))
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    fun result(ok: Boolean, kind: MediaKind) {
        val name = pending ?: return
        pending = null
        val file = files.resolve(MediaAttachment(name, 0, kind), folder)
        if (ok) captured(file, kind) else file.delete()
    }
    val photo = rememberLauncherForActivityResult(TakePicture()) { result(it, MediaKind.PHOTO) }
    val film = rememberLauncherForActivityResult(CaptureVideo()) { result(it, MediaKind.VIDEO) }
    val photos = rememberLauncherForActivityResult(PickMultipleVisualMedia(10)) { pick(it, MediaKind.PHOTO) }
    val video = rememberLauncherForActivityResult(PickVisualMedia()) { pick(listOfNotNull(it), MediaKind.VIDEO) }

    fun launchMedia(kind: MediaKind, camera: Boolean) {
        message = null
        try {
            if (camera) {
                val file = files.create(folder, kind)
                pending = file.name
                val uri = files.captureUri(context, file)
                if (kind == MediaKind.PHOTO) photo.launch(uri) else film.launch(uri)
            } else if (kind == MediaKind.PHOTO) photos.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            else video.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly))
        } catch (_: Exception) {
            result(false, kind)
            message = if (camera) R.string.camera_error else R.string.picker_error
        }
    }

    fun start() {
        try {
            val note = AudioNote(files.create(folder, MediaKind.AUDIO))
            note.start(context)
            started = SystemClock.elapsedRealtime()
            recording = note
            onBusy(true)
            message = null
        } catch (_: Exception) { message = R.string.recording_error }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) {
        if (it) start() else message = R.string.microphone_denied
    }
    LifecycleStartEffect(folder) {
        onStopOrDispose {
            recording?.let {
                it.cancel()
                recording = null
                onBusy(false)
                message = R.string.recording_cancelled
            }
        }
    }
    Panel {
        Heading(stringResource(R.string.media))
        listOf(MediaKind.PHOTO, MediaKind.VIDEO).forEach { kind ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ launchMedia(kind, true) }, Modifier.weight(1f), enabled) {
                    Text(if (kind == MediaKind.PHOTO) stringResource(R.string.take_photo) else stringResource(R.string.record_video))
                }
                OutlinedButton({ launchMedia(kind, false) }, Modifier.weight(1f), enabled) {
                    Text(if (kind == MediaKind.PHOTO) stringResource(R.string.choose_photo) else stringResource(R.string.choose_video))
                }
            }
        }
        val note = recording
        if (note == null) {
            OutlinedButton({
                val mic = Manifest.permission.RECORD_AUDIO
                if (ContextCompat.checkSelfPermission(context, mic) == PackageManager.PERMISSION_GRANTED) start()
                else permission.launch(mic)
            }, Modifier.fillMaxWidth(), enabled) { Text(stringResource(R.string.record_audio)) }
        } else {
            var time by remember { mutableLongStateOf(0) }
            LaunchedEffect(note) {
                while (true) {
                    time = SystemClock.elapsedRealtime() - started
                    delay(250)
                }
            }
            Button({
                recording = null
                try { captured(note.finish(), MediaKind.AUDIO) }
                catch (_: Exception) {
                    onBusy(false)
                    message = R.string.audio_save_error
                }
            }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.stop_recording, elapsed(time))) }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        MediaList(items, folder, change.takeIf { enabled })
    }
}
