package com.example.apiarymanager.ui

import android.media.MediaPlayer
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.apiarymanager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

internal fun elapsed(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Composable
internal fun MediaList(
    items: List<MediaAttachment>,
    folder: String? = null,
    change: ((List<MediaAttachment>) -> Unit)? = null,
) {
    val files = MediaFiles(LocalContext.current.filesDir)
    var viewing by remember { mutableStateOf<String?>(null) }
    items.forEach { item ->
        key(item.fileName) {
            val file = files.resolve(item, folder)
            val title = when (item.kind) {
                MediaKind.PHOTO -> item.category ?: "Фотография"
                else -> "${item.kind.label} · ${elapsed(item.durationMs)}"
            }
            Card(onClick = { viewing = item.fileName }, modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                if (item.kind == MediaKind.PHOTO) {
                    Picture(file, false, Modifier.fillMaxWidth().height(150.dp))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { viewing = item.fileName }) { Text("Открыть") }
                }
            }
            if (change != null) {
                if (item.kind == MediaKind.PHOTO) {
                    Choice("Категория · $title", photoCategories, { it }) { category ->
                        change(items.map { if (it == item) item.copy(category = category) else it })
                    }
                }
                TextButton(onClick = {
                    if (item.inspectionId == 0L) file.delete()
                    change(items - item)
                }) { Text("Удалить вложение", color = MaterialTheme.colorScheme.error) }
            }
            if (viewing == item.fileName) Viewer(item, title, file) { viewing = null }
        }
    }
}

@Composable
private fun Picture(file: File, full: Boolean, modifier: Modifier) {
    var loading by remember(file) { mutableStateOf(true) }
    val bitmap by produceState<android.graphics.Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { photo(file, if (full) 4096 else 768) }.getOrNull() }
        loading = false
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (loading) CircularProgressIndicator()
        else if (image == null) Text("Фото отсутствует или повреждено")
        else {
            var zoom by remember { mutableFloatStateOf(1f) }
            var x by remember { mutableFloatStateOf(0f) }
            var y by remember { mutableFloatStateOf(0f) }
            val gestures = if (!full) Modifier else Modifier.pointerInput(file) {
                detectTransformGestures { _, pan, scale, _ ->
                    zoom = (zoom * scale).coerceIn(1f, 6f)
                    val dx = size.width * (zoom - 1) / 2
                    val dy = size.height * (zoom - 1) / 2
                    x = (x + pan.x).coerceIn(-dx, dx)
                    y = (y + pan.y).coerceIn(-dy, dy)
                }
            }
            Image(image.asImageBitmap(), "Фотография осмотра", Modifier.fillMaxSize().then(gestures).graphicsLayer {
                scaleX = zoom; scaleY = zoom; translationX = x; translationY = y
            })
        }
    }
}

@Composable
private fun Viewer(item: MediaAttachment, title: String, file: File, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Heading(title) }
                    TextButton(onClick = close) { Text("Закрыть") }
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (!file.isFile) Text("Файл отсутствует")
                    else when (item.kind) {
                        MediaKind.PHOTO -> Picture(file, true, Modifier.fillMaxSize())
                        MediaKind.AUDIO -> AudioPlayer(file)
                        MediaKind.VIDEO -> Movie(file)
                    }
                }
            }
        }
    }
}

@Composable
private fun Movie(file: File) {
    val context = LocalContext.current
    val video = remember(file) { VideoView(context) }
    var error by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    if (error) {
        Text("Не удалось воспроизвести видео")
        return
    }
    AndroidView(factory = { video }, modifier = Modifier.fillMaxWidth().wrapContentHeight())
    LifecycleStartEffect(video) {
        val controls = MediaController(context)
        video.setMediaController(controls)
        video.setOnErrorListener { _, _, _ -> error = true; true }
        video.setOnPreparedListener {
            if (position > 0) video.seekTo(position)
            video.start()
            controls.show(3000)
        }
        video.setVideoPath(file.path)
        onStopOrDispose {
            position = video.currentPosition.coerceAtLeast(0)
            controls.hide()
            video.setOnPreparedListener(null)
            video.stopPlayback()
        }
    }
}

@Composable
private fun AudioPlayer(file: File) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var seeking by remember { mutableStateOf(false) }
    LifecycleStartEffect(file) {
        val audio = MediaPlayer()
        audio.setOnErrorListener { _, _, _ -> error = true; playing = false; player = null; true }
        audio.setOnPreparedListener {
            duration = it.duration
            it.seekTo(position)
            player = it
        }
        audio.setOnCompletionListener { playing = false; position = 0; it.seekTo(0) }
        try {
            audio.setDataSource(file.path)
            audio.prepareAsync()
        } catch (_: Exception) { error = true }
        onStopOrDispose {
            playing = false
            player = null
            audio.release()
        }
    }
    LaunchedEffect(playing, player) {
        while (playing) {
            if (!seeking) position = player?.currentPosition ?: 0
            delay(200)
        }
    }
    val active = player
    when {
        error -> Text("Не удалось воспроизвести аудиозаметку")
        active == null -> CircularProgressIndicator()
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${elapsed(position.toLong())} / ${elapsed(duration.toLong())}")
            Slider(value = position.toFloat(), onValueChange = { seeking = true; position = it.toInt() },
                valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                onValueChangeFinished = { active.seekTo(position); seeking = false })
            Button(onClick = {
                if (playing) active.pause() else active.start()
                playing = !playing
            }) { Text(if (playing) "Пауза" else if (position > 0) "Продолжить" else "Воспроизвести") }
        }
    }
}
