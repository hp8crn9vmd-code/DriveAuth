// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import app.driveauth.carlife.Bodies
import app.driveauth.carlife.Channel
import app.driveauth.carlife.Cmd
import app.driveauth.carlife.Message
import app.driveauth.carlife.Module

/**
 * Decides what goes to the head unit for desktop sound. Pure logic with an injected clock, so it is unit-tested.
 *
 * Music (MEDIA channel, 48 kHz stereo): the first sound sends MUSIC=1 and MEDIA_INIT; after [MEDIA_IDLE_MS] of
 * silence the channel is released with MEDIA_PAUSE and MUSIC=0, and the next sound starts it again.
 *
 * Navigation prompts (TTS channel, 16 kHz mono): NAVI=1 first, TTS_INIT [TTS_INIT_AFTER_NAVI_MS] later with the
 * prompt held until then, [TTS_PREROLL_MS] of silence so the head unit opens its path in time, and TTS_STOP plus
 * NAVI=0 only after [TTS_STOP_DELAY_MS] of quiet, because prompts arrive in pieces. Music is not paused while a
 * prompt is active or within [MEDIA_AFTER_TTS_MS] after it.
 *
 * Timings follow what AutoBridge recorded from real head units (docs/adr there).
 */
class AudioSequencer(private val send: (Message) -> Unit, private val sendAudio: (Message) -> Unit) {
    private var mediaOn = false
    private var mediaQuietSince = -1L

    private var naviAt = -1L
    private var ttsOn = false
    private var ttsQuietSince = -1L
    private var ttsStoppedAt = Long.MIN_VALUE / 2
    private val ttsHeld = ArrayList<ByteArray>()

    fun onMedia(pcm: ByteArray, silent: Boolean, now: Long) {
        if (!mediaOn) {
            if (silent) return
            send(cmd(Cmd.MODULE_STATUS, Bodies.moduleStatus(Module.MUSIC, 1)))
            sendAudio(Message(Channel.MEDIA, Cmd.MEDIA_INIT, Bodies.audioInit(48_000, 2, 16)))
            mediaOn = true
        }
        mediaQuietSince = if (silent) (if (mediaQuietSince < 0) now else mediaQuietSince) else -1L
        sendAudio(Message(Channel.MEDIA, Cmd.MEDIA_DATA, pcm, now.toInt()))
        tick(now)
    }

    fun onNavigation(pcm: ByteArray, silent: Boolean, now: Long) {
        if (naviAt < 0) {
            if (silent) return
            send(cmd(Cmd.MODULE_STATUS, Bodies.moduleStatus(Module.NAVI, 1)))
            naviAt = now
        }
        ttsQuietSince = if (silent) (if (ttsQuietSince < 0) now else ttsQuietSince) else -1L
        if (!ttsOn) {
            ttsHeld += pcm
            tick(now)
        } else {
            sendAudio(Message(Channel.TTS, Cmd.TTS_DATA, pcm, now.toInt()))
            tick(now)
        }
    }

    /** Call regularly (about every 100 ms) and with every chunk. */
    fun tick(now: Long) {
        if (naviAt >= 0 && !ttsOn && now - naviAt >= TTS_INIT_AFTER_NAVI_MS) {
            sendAudio(Message(Channel.TTS, Cmd.TTS_INIT, Bodies.audioInit(16_000, 1, 16)))
            val preroll = ByteArray(TTS_PREROLL_MS * 32)
            var p = 0
            while (p < preroll.size) {
                val n = minOf(PREROLL_CHUNK, preroll.size - p)
                sendAudio(Message(Channel.TTS, Cmd.TTS_DATA, preroll.copyOf(n), now.toInt()))
                p += n
            }
            ttsHeld.forEach { sendAudio(Message(Channel.TTS, Cmd.TTS_DATA, it, now.toInt())) }
            ttsHeld.clear()
            ttsOn = true
        }
        if (ttsOn && ttsQuietSince >= 0 && now - ttsQuietSince >= TTS_STOP_DELAY_MS) {
            sendAudio(Message(Channel.TTS, Cmd.TTS_STOP, ByteArray(0)))
            send(cmd(Cmd.MODULE_STATUS, Bodies.moduleStatus(Module.NAVI, 0)))
            ttsOn = false
            naviAt = -1L
            ttsQuietSince = -1L
            ttsStoppedAt = now
        }
        val ttsBusy = naviAt >= 0 || now - ttsStoppedAt < MEDIA_AFTER_TTS_MS
        if (mediaOn && !ttsBusy && mediaQuietSince >= 0 && now - mediaQuietSince >= MEDIA_IDLE_MS) {
            sendAudio(Message(Channel.MEDIA, Cmd.MEDIA_PAUSE, ByteArray(0)))
            send(cmd(Cmd.MODULE_STATUS, Bodies.moduleStatus(Module.MUSIC, 0)))
            mediaOn = false
            mediaQuietSince = -1L
        }
    }

    private fun cmd(type: Int, body: ByteArray) = Message(Channel.CMD, type, body)

    companion object {
        const val MEDIA_IDLE_MS = 3_000L
        const val TTS_INIT_AFTER_NAVI_MS = 300L
        const val TTS_PREROLL_MS = 400
        const val TTS_STOP_DELAY_MS = 1_500L
        const val MEDIA_AFTER_TTS_MS = 300L
        private const val PREROLL_CHUNK = 4096

        /** True when every 16-bit little-endian sample is within [threshold] of zero. */
        fun isSilent(pcm: ByteArray, length: Int = pcm.size, threshold: Int = 16): Boolean {
            var i = 0
            while (i + 1 < length) {
                val s = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
                if (s > threshold || s < -threshold) return false
                i += 2
            }
            return true
        }
    }
}
