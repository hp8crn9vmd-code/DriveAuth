// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.link

import app.driveauth.carlife.Message
import java.util.ArrayDeque

/**
 * Outgoing messages for one link. Control messages always go first, then audio, then video. Video is bounded: when the head unit falls
 * behind, queued video is dropped and nothing more is accepted until the next key frame, so the decoder never sees
 * a frame whose reference was dropped.
 */
class SendQueue(private val maxVideoFrames: Int = 30, private val maxAudio: Int = 100) {
    private val lock = Object()
    private val control = ArrayDeque<Message>()
    private val audio = ArrayDeque<Message>()
    private val video = ArrayDeque<Message>()
    private var waitingForKey = false
    private var closed = false

    var droppedVideo = 0L
        private set
    var droppedAudio = 0L
        private set

    fun offerControl(m: Message) = synchronized(lock) {
        if (closed) return
        control.addLast(m)
        lock.notifyAll()
    }

    /** Queues audio after control and before video. When full, the oldest audio is dropped: late sound is useless. */
    fun offerAudio(m: Message) = synchronized(lock) {
        if (closed) return
        while (audio.size >= maxAudio) {
            audio.pollFirst()
            droppedAudio++
        }
        audio.addLast(m)
        lock.notifyAll()
    }

    /** Queues a video frame. Returns true when the caller should ask the encoder for a key frame. */
    fun offerVideo(m: Message, isKey: Boolean): Boolean = synchronized(lock) {
        if (closed) return false
        if (waitingForKey && !isKey) {
            droppedVideo++
            return false
        }
        if (isKey) waitingForKey = false
        if (video.size >= maxVideoFrames) {
            droppedVideo += video.size
            video.clear()
            if (!isKey) {
                droppedVideo++
                waitingForKey = true
                return true
            }
        }
        video.addLast(m)
        lock.notifyAll()
        false
    }

    /** Blocks until a message is available. Returns null once closed. */
    fun take(): Message? = synchronized(lock) {
        while (!closed && control.isEmpty() && audio.isEmpty() && video.isEmpty()) lock.wait()
        if (closed) return null
        control.pollFirst() ?: audio.pollFirst() ?: video.pollFirst()
    }

    fun videoBacklog(): Int = synchronized(lock) { video.size }

    fun close() = synchronized(lock) {
        closed = true
        control.clear()
        audio.clear()
        video.clear()
        lock.notifyAll()
    }
}
