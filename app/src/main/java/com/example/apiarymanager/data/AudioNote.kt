package com.example.apiarymanager.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** The recorder belongs to a single foreground inspection editor. */
class AudioNote(private val file: File) {
    private var active: MediaRecorder? = null

    @Suppress("DEPRECATION")
    fun start(context: Context) {
        check(active == null)
        val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        active = recorder
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setOutputFile(file.path)
            recorder.prepare()
            recorder.start()
        } catch (error: Exception) {
            cancel()
            throw error
        }
    }

    fun finish(): File {
        val recorder = checkNotNull(active)
        active = null
        try {
            recorder.stop()
            return file
        } catch (failure: Exception) {
            file.delete()
            throw failure
        } finally { recorder.release() }
    }

    fun cancel() {
        val recorder = active ?: return
        active = null
        try { recorder.release() } finally { file.delete() }
    }
}
