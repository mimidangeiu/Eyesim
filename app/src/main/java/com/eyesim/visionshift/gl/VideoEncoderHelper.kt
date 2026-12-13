package com.eyesim.visionshift.gl

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.view.Surface
import java.io.File

/**
 * Manages MediaRecorder configured with VideoSource.SURFACE so OpenGL frames (with filters)
 * are encoded directly into MP4 alongside optional microphone audio.
 */
class VideoEncoderHelper(private val context: Context) {

    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var inputSurface: Surface? = null

    @Volatile
    var isRecording: Boolean = false
        private set

    var activeWidth: Int = 720
        private set
    var activeHeight: Int = 1280
        private set

    fun prepareAndStart(
        targetFile: File,
        width: Int,
        height: Int,
        withAudio: Boolean
    ): Surface? {
        stopInternal(deleteFile = true)

        val candidates = if (width > 720) {
            listOf(Pair(width, height), Pair(720, 1280))
        } else {
            listOf(Pair(width, height))
        }

        for ((w, h) in candidates) {
            val recorder = createRecorder()
            val prepared = runCatching {
                if (withAudio) {
                    recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                }
                recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setOutputFile(targetFile.absolutePath)
                recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                if (withAudio) {
                    recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    recorder.setAudioEncodingBitRate(128_000)
                    recorder.setAudioSamplingRate(44_100)
                }
                recorder.setVideoEncodingBitRate(if (w >= 1080) 8_000_000 else 4_500_000)
                recorder.setVideoFrameRate(30)
                recorder.setVideoSize(w, h)
                recorder.prepare()
                val surface = recorder.surface
                recorder.start()

                mediaRecorder = recorder
                inputSurface = surface
                outputFile = targetFile
                activeWidth = w
                activeHeight = h
                isRecording = true
                surface
            }
            if (prepared.isSuccess) {
                return prepared.getOrNull()
            } else {
                runCatching { recorder.reset() }
                runCatching { recorder.release() }
            }
        }
        return null
    }

    /**
     * Stops the current recording and returns the completed MP4 file, or null if too short/failed.
     */
    fun stopRecording(): File? {
        return stopInternal(deleteFile = false)
    }

    fun release() {
        stopInternal(deleteFile = false)
    }

    private fun stopInternal(deleteFile: Boolean): File? {
        val recorder = mediaRecorder
        val file = outputFile
        val wasRecording = isRecording

        mediaRecorder = null
        outputFile = null
        isRecording = false

        var validFile: File? = null
        if (recorder != null && wasRecording) {
            val stoppedCleanly = runCatching {
                recorder.stop()
            }.isSuccess
            runCatching { recorder.reset() }
            runCatching { recorder.release() }

            if (!deleteFile && stoppedCleanly && file != null && file.exists() && file.length() > 1024L) {
                validFile = file
            } else {
                file?.delete()
            }
        } else if (recorder != null) {
            runCatching { recorder.release() }
        }

        inputSurface?.release()
        inputSurface = null
        return validFile
    }

    @Suppress("DEPRECATION")
    private fun createRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
    }
}
