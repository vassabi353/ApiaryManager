package com.example.apiarymanager

import android.Manifest
import android.media.*
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.MediaList
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

class PlaybackTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val files = MediaFiles(context.filesDir)
    private val folder = UUID.randomUUID().toString()

    @After fun cleanup() = files.discard(folder)

    @Test
    fun emulatorAudioRecordPauseSeekResumeAndRemove() {
        Assume.assumeTrue(Build.HARDWARE.startsWith("ranchu") && Build.VERSION.SDK_INT >= 28)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val file = files.create(folder, MediaKind.AUDIO)
        val note = AudioNote(file)
        try {
            note.start(context)
            Thread.sleep(2800)
            note.finish()
        } finally { note.cancel() }
        val audio = files.inspect(file, MediaKind.AUDIO)
        assertTrue(audio.durationMs > 1000)
        var removed = false
        compose.setContent {
            Column { MediaList(listOf(audio), folder) { removed = it.isEmpty() } }
        }
        compose.onNodeWithText("Открыть").performClick()
        compose.waitUntil(8000) { compose.onAllNodesWithText("Воспроизвести").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Воспроизвести").performClick()
        compose.onNodeWithText("Пауза").performClick()
        compose.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress)).performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetProgress
        ) { it(500f) }
        compose.onNodeWithText("Продолжить").performClick()
        compose.onNodeWithText("Закрыть").performClick()
        compose.onNodeWithText("Удалить вложение").performClick()
        compose.runOnIdle { assertTrue(removed && !file.exists()) }
    }

    @Test
    fun syntheticVideoWithPlayback() {
        val file = files.create(folder, MediaKind.VIDEO)
        encode(file)
        val item = files.inspect(file, MediaKind.VIDEO)
        assertTrue(item.durationMs > 0)
        compose.setContent { Column { MediaList(listOf(item), folder) } }
        compose.onNodeWithText("Открыть").performClick()
        Thread.sleep(1000)
        compose.onNodeWithText("Не удалось воспроизвести видео").assertDoesNotExist()
        compose.onNodeWithText("Закрыть").performClick()
    }

    // Короткий синтетический клип без камеры, звука и внешнего хранилища.
    private fun encode(file: File) {
        val format = MediaFormat.createVideoFormat("video/avc", 320, 240).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 400000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 10)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType("video/avc")
        val mux = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            var track = -1
            var frame = 0
            val info = MediaCodec.BufferInfo()
            repeat(400) {
                val input = if (frame <= 30) encoder.dequeueInputBuffer(10000) else -1
                if (input >= 0) {
                    val bytes = ByteArray(320 * 240 * 3 / 2) { (90 + frame).toByte() }
                    encoder.getInputBuffer(input)!!.put(bytes)
                    encoder.queueInputBuffer(input, 0, bytes.size, frame * 100000L,
                        if (frame == 30) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    frame++
                }
                val output = encoder.dequeueOutputBuffer(info, 10000)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(encoder.outputFormat)
                    mux.start()
                } else if (output >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        mux.writeSampleData(track, encoder.getOutputBuffer(output)!!, info)
                    }
                    encoder.releaseOutputBuffer(output, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        mux.stop()
                        return
                    }
                }
            }
            fail("Таймаут кодирования")
        } finally {
            encoder.release()
            mux.release()
        }
    }
}
