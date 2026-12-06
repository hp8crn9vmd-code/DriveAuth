// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import app.driveauth.carlife.Bodies
import app.driveauth.carlife.Channel
import app.driveauth.carlife.Cmd
import app.driveauth.carlife.Message
import app.driveauth.carlife.Module

/** Asks the head unit for its microphone while some app records, and releases it afterwards. */
class MicGate(private val send: (Message) -> Unit) {
    var open = false
        private set

    fun update(recording: Boolean) {
        if (recording == open) return
        open = recording
        if (recording) {
            send(Message(Channel.CMD, Cmd.MODULE_STATUS, Bodies.moduleStatus(Module.VR, 1)))
            send(Message(Channel.CMD, Cmd.MIC_RECORD_RECOG_START, ByteArray(0)))
        } else {
            send(Message(Channel.CMD, Cmd.MIC_RECORD_END, ByteArray(0)))
            send(Message(Channel.CMD, Cmd.MODULE_STATUS, Bodies.moduleStatus(Module.VR, 0)))
        }
    }
}
