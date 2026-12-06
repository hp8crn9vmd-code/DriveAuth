// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.link

import app.driveauth.carlife.Channel
import app.driveauth.carlife.Cmd
import app.driveauth.carlife.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SendQueueTest {
    private fun v(n: Int) = Message(Channel.VIDEO, Cmd.VIDEO_DATA, byteArrayOf(n.toByte()))
    private fun c(type: Int) = Message(Channel.CMD, type, ByteArray(0))

    @Test fun controlGoesBeforeVideo() {
        val q = SendQueue()
        q.offerVideo(v(1), true)
        q.offerControl(c(Cmd.FOREGROUND))
        assertEquals(Cmd.FOREGROUND, q.take()!!.type)
        assertEquals(Cmd.VIDEO_DATA, q.take()!!.type)
    }

    @Test fun overflowDropsUntilNextKeyFrame() {
        val q = SendQueue(maxVideoFrames = 3)
        repeat(3) { assertFalse(q.offerVideo(v(it), it == 0)) }
        assertTrue(q.offerVideo(v(3), false))
        assertEquals(0, q.videoBacklog())
        assertFalse(q.offerVideo(v(4), false))
        assertEquals(0, q.videoBacklog())
        assertFalse(q.offerVideo(v(5), true))
        assertEquals(1, q.videoBacklog())
        assertEquals(5L, q.droppedVideo)
    }

    @Test fun audioBetweenControlAndVideoAndDropsOldest() {
        val q = SendQueue(maxAudio = 2)
        q.offerVideo(v(9), true)
        repeat(3) { q.offerAudio(Message(Channel.MEDIA, Cmd.MEDIA_DATA, byteArrayOf(it.toByte()))) }
        q.offerControl(c(Cmd.FOREGROUND))
        assertEquals(Cmd.FOREGROUND, q.take()!!.type)
        assertEquals(1, q.take()!!.body[0].toInt())
        assertEquals(2, q.take()!!.body[0].toInt())
        assertEquals(Cmd.VIDEO_DATA, q.take()!!.type)
        assertEquals(1L, q.droppedAudio)
    }

    @Test fun closedQueueReturnsNull() {
        val q = SendQueue()
        q.close()
        assertNull(q.take())
    }
}
