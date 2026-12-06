// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface

/**
 * H.264 hardware encoder fed by a Surface. Output frames are handed to [onFrame] on the encoder thread, already
 * shaped for CarLife (SPS/PPS in front of the first key frame).
 */
class VideoEncoder(
    val width: Int,
    val height: Int,
    private val fps: Int,
    private val bitrate: Int,
    private val onFrame: (data: ByteArray, isKey: Boolean) -> Unit,
) {
    private val thread = HandlerThread("video-encoder").apply { start() }
    private val handler = Handler(thread.looper)
    private val shaper = FrameShaper()
    private var codec: MediaCodec? = null
    lateinit var surface: Surface
        private set

    fun start() {
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            c.configure(format(baseline = true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: Exception) {
            Log.w(TAG, "baseline profile refused, using encoder default: ${e.message}")
            c.reset()
            c.configure(format(baseline = false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        surface = c.createInputSurface()
        c.setCallback(object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit

            override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                val buf = codec.getOutputBuffer(index)
                if (buf != null && info.size > 0) {
                    val data = ByteArray(info.size)
                    buf.position(info.offset)
                    buf.get(data)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        shaper.onConfig(data)
                    } else {
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        shaper.shape(data, key)?.let { onFrame(it, key) }
                    }
                }
                codec.releaseOutputBuffer(index, false)
            }

            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                Log.e(TAG, "encoder error", e)
            }

            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) = Unit
        }, handler)
        c.start()
        codec = c
    }

    private fun format(baseline: Boolean) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        // Repeat the last frame on a still screen so the head unit keeps receiving video.
        setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
        if (baseline) setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
    }

    /** Asks for a key frame now; the next one also carries SPS/PPS when [withConfig] is set. */
    fun requestKeyFrame(withConfig: Boolean = false) = handler.post {
        if (withConfig) shaper.reset()
        codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
    }

    fun release() {
        handler.post {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            codec?.release()
            codec = null
            if (::surface.isInitialized) surface.release()
            thread.quitSafely()
        }
    }

    companion object {
        private const val TAG = "DriveAuth"
    }
}
