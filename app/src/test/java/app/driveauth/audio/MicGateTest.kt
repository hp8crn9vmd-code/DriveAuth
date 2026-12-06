// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import app.driveauth.carlife.Cmd
import app.driveauth.carlife.Message
import org.junit.Assert.assertEquals
import org.junit.Test

class MicGateTest {
    private val sent = ArrayList<Message>()
    private val gate = MicGate { sent += it }

    @Test fun opensOnceAndCloses() {
        gate.update(true)
        gate.update(true)
        assertEquals(listOf(Cmd.MODULE_STATUS, Cmd.MIC_RECORD_RECOG_START), sent.map { it.type })
        sent.clear()
        gate.update(false)
        assertEquals(listOf(Cmd.MIC_RECORD_END, Cmd.MODULE_STATUS), sent.map { it.type })
    }

    @Test fun nothingWhenAlreadyClosed() {
        gate.update(false)
        assertEquals(0, sent.size)
    }
}
