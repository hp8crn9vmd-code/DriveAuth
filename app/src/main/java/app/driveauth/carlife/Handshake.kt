// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

import app.driveauth.DesktopSize

/** What the session layer must do in response to a head-unit message. */
sealed interface Action {
    data class Send(val message: Message) : Action
    data class SendLater(val delayMs: Long, val message: Message) : Action
    data class VideoConfigured(val video: VideoInfo, val requested: VideoInfo) : Action
    data object VideoStart : Action
    data object VideoPause : Action
    data class FrameRate(val fps: Int) : Action
    data class Touch(val event: TouchEvent) : Action
    data class Key(val code: Int) : Action
    data class MicData(val pcm: ByteArray) : Action
    data class FeatureConfig(val values: Map<String, Int>) : Action
    data class Note(val text: String) : Action
    data object HeadUnitExit : Action
}

/**
 * Phone-side CarLife handshake as a pure state machine: one head-unit message in, a list of actions out.
 * It does no I/O and keeps no clock, so it is unit-tested directly.
 *
 * Head-unit authentication (HU_AUTHEN_REQUEST) is not answered: answering it needs a vendor key, which DriveAuth
 * does not ship. Head units that require it will not connect.
 */
class Handshake(
    private val phone: PhoneInfo,
    private val desktopSize: () -> DesktopSize,
    private val screenOn: () -> Boolean = { true },
    private val carlifeVersion: String = "8.6.7",
) {
    var huMajor = 0
        private set
    var video: VideoInfo? = null
        private set
    var features: Map<String, Int> = emptyMap()
        private set
    private var matched = false

    /** False when the head unit says its microphone is not to be used (VOICE_MIC 1 = phone, 2 = none). */
    val headUnitMic: Boolean get() = (features["VOICE_MIC"] ?: 0) == 0

    fun onMessage(m: Message): List<Action> = when (m.channel) {
        Channel.CMD -> onCmd(m)
        Channel.TOUCH -> onTouch(m)
        Channel.VR -> if (m.type == Cmd.VR_MIC_DATA && m.body.isNotEmpty()) listOf(Action.MicData(m.body)) else emptyList()
        else -> emptyList()
    }

    private fun onCmd(m: Message): List<Action> = when (m.type) {
        Cmd.HU_PROTOCOL_VERSION -> onVersion(m.body)
        Cmd.CARLIFE_DATA_SUBSCRIBE ->
            listOf(cmd(Cmd.CARLIFE_DATA_SUBSCRIBE_DONE, Bodies.subscribeDone(m.body, SUPPORTED_SUBSCRIPTIONS)))
        Cmd.STATISTIC_INFO -> listOf(
            cmd(Cmd.MD_AUTHEN_RESULT, Bodies.authenResult(true)),
            cmd(Cmd.MD_FEATURE_CONFIG_REQUEST),
            cmd(Cmd.CAR_DATA_SUBSCRIBE),
        )
        Cmd.HU_AUTHEN_REQUEST -> listOf(Action.Note("head unit asked for authentication; not supported"))
        Cmd.HU_FEATURE_CONFIG_RESPONSE -> {
            features = Bodies.parseFeatureConfig(m.body)
            listOf(Action.FeatureConfig(features))
        }
        Cmd.VIDEO_ENCODER_INIT -> onVideoInit(m.body)
        Cmd.VIDEO_ENCODER_START -> listOf(Action.VideoStart)
        Cmd.VIDEO_ENCODER_PAUSE -> listOf(Action.VideoPause)
        Cmd.VIDEO_ENCODER_FRAME_RATE_CHANGE -> {
            val fps = ProtoReader.int(m.body, 1).coerceIn(1, 60)
            listOf(cmd(Cmd.VIDEO_ENCODER_FRAME_RATE_CHANGE_DONE, Bodies.frameRate(fps)), Action.FrameRate(fps))
        }
        Cmd.VIDEO_ENCODER_JPEG -> listOf(cmd(Cmd.VIDEO_ENCODER_JPEG_ACK))
        Cmd.GO_TO_FOREGROUND -> listOf(cmd(Cmd.FOREGROUND))
        Cmd.HU_INFO, Cmd.HU_AUTHEN_RESULT, Cmd.MODULE_CONTROL,
        Cmd.CARLIFE_DATA_SUBSCRIBE_START, Cmd.CARLIFE_DATA_SUBSCRIBE_STOP -> emptyList()
        else -> listOf(Action.Note("unhandled CMD 0x${m.type.toString(16)} (${m.body.size} bytes)"))
    }

    private fun onVersion(body: ByteArray): List<Action> {
        if (matched) return emptyList()
        matched = true
        huMajor = Bodies.parseVersion(body).first
        val out = mutableListOf<Action>(
            cmd(Cmd.PROTOCOL_VERSION_MATCH_STATUS, Bodies.versionMatch(true)),
            cmd(Cmd.FOREGROUND),
        )
        if (screenOn()) out += cmd(Cmd.SCREEN_ON)
        out += cmd(Cmd.MD_INFO, Bodies.phoneInfo(phone, carlifeVersion))
        out += Action.SendLater(MODULE_STATUS_DELAY_MS, msg(Cmd.MODULE_STATUS, Bodies.idleModules(huMajor)))
        return out
    }

    private fun onVideoInit(body: ByteArray): List<Action> {
        val req = Bodies.parseVideo(body)
        val chosen = video ?: run {
            val (w, h) = DesktopSize.resolve(desktopSize(), req.width, req.height)
            val fps = if (req.fps in 1..60) req.fps else DEFAULT_FPS
            VideoInfo(w, h, fps).also { video = it }
        }
        return listOf(
            cmd(Cmd.VIDEO_ENCODER_INIT_DONE, Bodies.video(chosen)),
            cmd(Cmd.FOREGROUND),
            Action.VideoConfigured(chosen, req),
        )
    }

    private fun onTouch(m: Message): List<Action> = when (m.type) {
        Cmd.TOUCH_ACTION -> listOf(Action.Touch(Bodies.parseTouch(m.body)))
        Cmd.TOUCH_HARD_KEY -> listOf(Action.Key(Bodies.parseKey(m.body)))
        else -> listOf(Action.Note("unhandled TOUCH 0x${m.type.toString(16)}"))
    }

    private fun msg(type: Int, body: ByteArray = EMPTY) = Message(Channel.CMD, type, body)
    private fun cmd(type: Int, body: ByteArray = EMPTY) = Action.Send(msg(type, body))

    companion object {
        const val MODULE_STATUS_DELAY_MS = 500L
        const val DEFAULT_FPS = 30
        private val EMPTY = ByteArray(0)
        /** Module ids answered as supported; matches what tested head units accepted. */
        private val SUPPORTED_SUBSCRIPTIONS = setOf(0, 2)
    }
}
