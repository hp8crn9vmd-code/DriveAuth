// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameParserTest {
    private fun hex(s: String) = s.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test fun encodesProtocolVersionLikeTheSpec() {
        val (outer, inner) = FrameEncoder.encode(Message(Channel.CMD, Cmd.HU_PROTOCOL_VERSION, hex("08 01 10 00")))
        assertArrayEquals(hex("00 00 00 01 00 00 00 0C"), outer)
        assertArrayEquals(hex("00 04 00 00 00 01 80 01 08 01 10 00"), inner)
    }

    @Test fun encodesVideoWithTwelveByteHeader() {
        val (outer, inner) = FrameEncoder.encode(Message(Channel.VIDEO, Cmd.VIDEO_DATA, hex("00 00 00 01 67"), time = 7))
        assertArrayEquals(hex("00 00 00 02 00 00 00 11"), outer)
        assertArrayEquals(hex("00 00 00 05 00 00 00 07 00 02 00 01 00 00 00 01 67"), inner)
    }

    @Test fun parsesByteByByte() {
        val (o, i) = FrameEncoder.encode(Message(Channel.TOUCH, Cmd.TOUCH_ACTION, hex("08 00 10 80 05 18 E8 02")))
        val p = FrameParser()
        val got = (o + i).flatMap { p.feed(byteArrayOf(it)) }
        assertEquals(1, got.size)
        assertEquals(TouchEvent(0, 640, 360, 0, 0), Bodies.parseTouch(got[0].body))
    }

    @Test fun parsesTwoMessagesInOneRead() {
        val a = FrameEncoder.encode(Message(Channel.CMD, Cmd.VIDEO_ENCODER_START, ByteArray(0)))
        val b = FrameEncoder.encode(Message(Channel.CMD, Cmd.HU_INFO, hex("0A 01 41")))
        val got = FrameParser().feed(a.first + a.second + b.first + b.second)
        assertEquals(listOf(Cmd.VIDEO_ENCODER_START, Cmd.HU_INFO), got.map { it.type })
    }

    @Test fun joinsHeaderAndBodySentInSeparateFrames() {
        // Seen on a VW head unit: inner header alone, then the body in the next outer frame.
        val data = hex("00 00 00 01 00 00 00 08  00 04 00 64 00 01 80 01  00 00 00 01 00 00 00 04  08 02 10 01")
        val got = FrameParser().feed(data)
        assertEquals(1, got.size)
        assertEquals(Cmd.HU_PROTOCOL_VERSION, got[0].type)
        assertEquals(2 to 1, Bodies.parseVersion(got[0].body))
    }

    @Test fun emptyCommandPassesThrough() {
        val got = FrameParser().feed(hex("00 00 00 01 00 00 00 08 00 00 00 00 00 01 80 09"))
        assertEquals(Cmd.VIDEO_ENCODER_START, got.single().type)
        assertTrue(got.single().body.isEmpty())
    }

    @Test(expected = ProtocolError::class)
    fun rejectsUnknownChannel() {
        FrameParser().feed(hex("00 00 00 09 00 00 00 00"))
    }
}
