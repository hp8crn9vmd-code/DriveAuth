// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

/** CarLife channel ids. CMD and TOUCH use an 8-byte inner header, the others a 12-byte one. */
object Channel {
    const val CMD = 1
    const val VIDEO = 2
    const val MEDIA = 3
    const val TTS = 4
    const val VR = 5
    const val TOUCH = 6

    fun hasShortHeader(channel: Int) = channel == CMD || channel == TOUCH
    fun isValid(channel: Int) = channel in CMD..TOUCH
}

/**
 * Message type codes. In the CMD range, bit 0x8000 set means head unit to phone.
 * Names follow the public CarLife sources.
 */
object Cmd {
    const val HU_PROTOCOL_VERSION = 0x00018001
    const val PROTOCOL_VERSION_MATCH_STATUS = 0x00010002
    const val HU_INFO = 0x00018003
    const val MD_INFO = 0x00010004
    const val VIDEO_ENCODER_INIT = 0x00018007
    const val VIDEO_ENCODER_INIT_DONE = 0x00010008
    const val VIDEO_ENCODER_START = 0x00018009
    const val VIDEO_ENCODER_PAUSE = 0x0001800A
    const val VIDEO_ENCODER_RESET = 0x0001800B
    const val VIDEO_ENCODER_FRAME_RATE_CHANGE = 0x0001800C
    const val VIDEO_ENCODER_FRAME_RATE_CHANGE_DONE = 0x0001000D
    const val SCREEN_ON = 0x00010018
    const val MIC_RECORD_WAKEUP_START = 0x00010022
    const val MIC_RECORD_END = 0x00010023
    const val MIC_RECORD_RECOG_START = 0x00010024
    const val FOREGROUND = 0x0001001B
    const val BACKGROUND = 0x0001001C
    const val GO_TO_FOREGROUND = 0x00018025
    const val MODULE_STATUS = 0x00010026
    const val STATISTIC_INFO = 0x00018027
    const val MODULE_CONTROL = 0x00018028
    const val CAR_DATA_SUBSCRIBE = 0x00010031
    const val CARLIFE_DATA_SUBSCRIBE = 0x00018043
    const val CARLIFE_DATA_SUBSCRIBE_DONE = 0x00010044
    const val CARLIFE_DATA_SUBSCRIBE_START = 0x00018045
    const val CARLIFE_DATA_SUBSCRIBE_STOP = 0x00018046
    const val HU_AUTHEN_REQUEST = 0x00018048
    const val HU_AUTHEN_RESULT = 0x0001804A
    const val MD_AUTHEN_RESULT = 0x0001004B
    const val MD_FEATURE_CONFIG_REQUEST = 0x00010051
    const val HU_FEATURE_CONFIG_RESPONSE = 0x00018052
    const val VIDEO_ENCODER_JPEG = 0x00018056
    const val VIDEO_ENCODER_JPEG_ACK = 0x00010057
    const val MD_EXIT = 0x00010059

    const val VIDEO_DATA = 0x00020001
    const val VIDEO_HEARTBEAT = 0x00020002

    const val MEDIA_INIT = 0x00030001
    const val MEDIA_STOP = 0x00030002
    const val MEDIA_PAUSE = 0x00030003
    const val MEDIA_DATA = 0x00030006
    const val TTS_INIT = 0x00040001
    const val TTS_STOP = 0x00040002
    const val TTS_DATA = 0x00040003
    const val VR_MIC_DATA = 0x00058001

    const val TOUCH_ACTION = 0x00068001
    const val TOUCH_HARD_KEY = 0x00068008
}

/** CarLife module ids used in MODULE_STATUS. */
object Module {
    const val PHONE = 1
    const val NAVI = 2
    const val MUSIC = 3
    const val VR = 4
    const val MIC = 6
}
