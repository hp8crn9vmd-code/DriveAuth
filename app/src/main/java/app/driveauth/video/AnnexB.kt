// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.video

/** Helpers for H.264 Annex-B buffers as MediaCodec produces them. */
object AnnexB {
    const val NAL_IDR = 5
    const val NAL_SPS = 7

    /** NAL unit types in order of appearance. Accepts 3- and 4-byte start codes. */
    fun nalTypes(data: ByteArray): List<Int> {
        val types = ArrayList<Int>()
        var i = 0
        while (i + 3 < data.size) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) {
                val start = when {
                    data[i + 2].toInt() == 1 -> i + 3
                    data[i + 2].toInt() == 0 && data[i + 3].toInt() == 1 -> i + 4
                    else -> -1
                }
                if (start in 0 until data.size) {
                    types += data[start].toInt() and 0x1F
                    i = start
                    continue
                }
            }
            i++
        }
        return types
    }

    fun startsWithSps(data: ByteArray) = nalTypes(data).firstOrNull() == NAL_SPS
}

/**
 * Decides what each encoded frame looks like on the wire. The first key frame carries SPS and PPS in front of it;
 * later key frames go bare unless [configOnEveryKey] is set (some head units want it, see SPEC 5.2).
 */
class FrameShaper(private val configOnEveryKey: Boolean = false) {
    private var config: ByteArray? = null
    private var sentConfig = false

    fun onConfig(data: ByteArray) {
        config = data
        sentConfig = false
    }

    /** Returns the bytes to send, or null if the frame must be dropped (no key frame sent yet). */
    fun shape(frame: ByteArray, isKey: Boolean): ByteArray? {
        if (!sentConfig && !isKey) return null
        if (!isKey) return frame
        val cfg = config
        val prepend = cfg != null && !AnnexB.startsWithSps(frame) && (!sentConfig || configOnEveryKey)
        sentConfig = true
        return if (prepend) cfg!! + frame else frame
    }

    /** Called when video (re)starts: the next key frame carries the config again. */
    fun reset() {
        sentConfig = false
    }
}
