// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

import app.driveauth.DesktopSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandshakeTest {
    private val phone = PhoneInfo("Xiaomi", "Redmi", "15C", "dev", "prod", "board", "hw", "15", 35, "ID", "fp", "inc")
    private var size: DesktopSize = DesktopSize.Auto
    private val hs = Handshake(phone, { size })

    private fun cmd(type: Int, body: ByteArray = ByteArray(0)) = Message(Channel.CMD, type, body)
    private fun sent(actions: List<Action>) = actions.filterIsInstance<Action.Send>().map { it.message.type }

    @Test fun versionStartsTheBatchOnce() {
        val a = hs.onMessage(cmd(Cmd.HU_PROTOCOL_VERSION, ProtoWriter().int(1, 2).int(2, 0).toByteArray()))
        assertEquals(listOf(Cmd.PROTOCOL_VERSION_MATCH_STATUS, Cmd.FOREGROUND, Cmd.SCREEN_ON, Cmd.MD_INFO), sent(a))
        val later = a.filterIsInstance<Action.SendLater>().single()
        assertEquals(Cmd.MODULE_STATUS, later.message.type)
        assertEquals(2, hs.huMajor)
        assertTrue(hs.onMessage(cmd(Cmd.HU_PROTOCOL_VERSION, ProtoWriter().int(1, 2).toByteArray())).isEmpty())
    }

    @Test fun statisticsGetAuthResultAndRequests() =
        assertEquals(
            listOf(Cmd.MD_AUTHEN_RESULT, Cmd.MD_FEATURE_CONFIG_REQUEST, Cmd.CAR_DATA_SUBSCRIBE),
            sent(hs.onMessage(cmd(Cmd.STATISTIC_INFO))),
        )

    @Test fun autoFollowsHeadUnitRequest() {
        val a = hs.onMessage(cmd(Cmd.VIDEO_ENCODER_INIT, Bodies.video(VideoInfo(1024, 768, 0))))
        val done = a.filterIsInstance<Action.Send>().first { it.message.type == Cmd.VIDEO_ENCODER_INIT_DONE }
        assertEquals(VideoInfo(1024, 768, 30), Bodies.parseVideo(done.message.body))
    }

    @Test fun repeatedInitKeepsTheFirstSize() {
        hs.onMessage(cmd(Cmd.VIDEO_ENCODER_INIT, Bodies.video(VideoInfo(1920, 720, 30))))
        size = DesktopSize.Fixed(800, 480)
        val a = hs.onMessage(cmd(Cmd.VIDEO_ENCODER_INIT, Bodies.video(VideoInfo(1024, 768, 30))))
        assertEquals(VideoInfo(1920, 720, 30), a.filterIsInstance<Action.VideoConfigured>().single().video)
    }

    @Test fun startPauseAndFrameRate() {
        assertEquals(listOf(Action.VideoStart), hs.onMessage(cmd(Cmd.VIDEO_ENCODER_START)))
        assertEquals(listOf(Action.VideoPause), hs.onMessage(cmd(Cmd.VIDEO_ENCODER_PAUSE)))
        val a = hs.onMessage(cmd(Cmd.VIDEO_ENCODER_FRAME_RATE_CHANGE, Bodies.frameRate(15)))
        assertEquals(listOf(Cmd.VIDEO_ENCODER_FRAME_RATE_CHANGE_DONE), sent(a))
        assertTrue(Action.FrameRate(15) in a)
    }

    @Test fun touchAndKeys() {
        val t = hs.onMessage(Message(Channel.TOUCH, Cmd.TOUCH_ACTION, ProtoWriter().int(1, 0).int(2, 5).int(3, 6).toByteArray()))
        assertEquals(listOf(Action.Touch(TouchEvent(0, 5, 6, 0, 0))), t)
        val k = hs.onMessage(Message(Channel.TOUCH, Cmd.TOUCH_HARD_KEY, ProtoWriter().int(1, 0x10).toByteArray()))
        assertEquals(listOf(Action.Key(0x10)), k)
    }

    @Test fun micDataAndVoiceMicFeature() {
        val a = hs.onMessage(Message(Channel.VR, Cmd.VR_MIC_DATA, byteArrayOf(1, 2)))
        assertTrue(a.single() is Action.MicData)
        assertTrue(hs.headUnitMic)
        val cfg = ProtoWriter().int(1, 1).message(2, ProtoWriter().string(1, "VOICE_MIC").int(2, 1)).toByteArray()
        hs.onMessage(cmd(Cmd.HU_FEATURE_CONFIG_RESPONSE, cfg))
        assertTrue(!hs.headUnitMic)
    }

    @Test fun authRequestIsNotAnswered() =
        assertTrue(sent(hs.onMessage(cmd(Cmd.HU_AUTHEN_REQUEST, ProtoWriter().string(1, "x").toByteArray()))).isEmpty())
}
