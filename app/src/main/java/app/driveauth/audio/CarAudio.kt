// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import android.content.Context
import android.media.AudioRecord
import android.os.SystemClock
import app.driveauth.Status
import app.driveauth.carlife.Message

/**
 * Desktop sound to the car while a session streams: one reader thread per captured stream feeds the
 * [AudioSequencer]; a ticker closes idle channels.
 */
class CarAudio(context: Context, send: (Message) -> Unit, sendAudio: (Message) -> Unit) {
    private val capture = LoopbackCapture(context)
    private val sequencer = AudioSequencer(send, sendAudio)
    private val lock = Object()
    @Volatile private var running = false
    private val threads = ArrayList<Thread>()
    private var streams: LoopbackCapture.Streams? = null

    fun start() {
        if (running) return
        val s = try {
            capture.open()
        } catch (e: Throwable) {
            Status.log("Car audio unavailable: ${e.javaClass.simpleName}: ${e.message}")
            return
        }
        streams = s
        running = true
        Status.log("Car audio on (${s.mode}).")
        threads += reader("audio-media", s.media, MEDIA_CHUNK) { pcm, silent, now -> sequencer.onMedia(pcm, silent, now) }
        s.navigation?.let { nav ->
            threads += reader("audio-nav", nav, NAV_CHUNK) { pcm, silent, now -> sequencer.onNavigation(pcm, silent, now) }
        }
        threads += Thread({
            while (running) {
                synchronized(lock) { sequencer.tick(SystemClock.elapsedRealtime()) }
                try {
                    Thread.sleep(100)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "audio-tick").apply { start() }
    }

    private fun reader(
        name: String,
        record: AudioRecord,
        chunk: Int,
        sink: (ByteArray, Boolean, Long) -> Unit,
    ): Thread = Thread({
        try {
            record.startRecording()
            val buf = ByteArray(chunk)
            while (running) {
                val n = record.read(buf, 0, chunk)
                if (n <= 0) {
                    if (n < 0) break
                    continue
                }
                val pcm = buf.copyOf(n)
                synchronized(lock) { sink(pcm, AudioSequencer.isSilent(pcm), SystemClock.elapsedRealtime()) }
            }
        } catch (e: Exception) {
            Status.log("Car audio ($name) stopped: ${e.javaClass.simpleName}")
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }, name).apply { start() }

    fun stop() {
        if (!running) return
        running = false
        threads.forEach { it.interrupt() }
        threads.clear()
        capture.close()
        streams = null
    }

    private companion object {
        const val MEDIA_CHUNK = 3840 // 20 ms of 48 kHz stereo 16-bit
        const val NAV_CHUNK = 1280 // 40 ms of 16 kHz mono 16-bit
    }
}
