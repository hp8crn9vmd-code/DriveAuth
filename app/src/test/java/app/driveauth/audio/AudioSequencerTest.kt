// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import app.driveauth.carlife.Cmd
import app.driveauth.carlife.Message
import app.driveauth.carlife.Module
import app.driveauth.carlife.ProtoReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSequencerTest {
    private val out = ArrayList<String>()
    private val seq = AudioSequencer(send = { out += describe(it) }, sendAudio = { out += describe(it) })
    private val loud = ByteArray(3840) { if (it % 2 == 1) 0x10 else 0 }
    private val quiet = ByteArray(3840)
    private val navLoud = ByteArray(1280) { if (it % 2 == 1) 0x10 else 0 }
    private val navQuiet = ByteArray(1280)

    private fun describe(m: Message): String = when (m.type) {
        Cmd.MODULE_STATUS -> {
            val item = ProtoReader.fields(m.body).first { it.number == 2 }.bytes!!
            "MODULE ${ProtoReader.int(item, 1)}=${ProtoReader.int(item, 2)}"
        }
        Cmd.MEDIA_INIT -> "MEDIA_INIT"
        Cmd.MEDIA_DATA -> "MEDIA_DATA"
        Cmd.MEDIA_PAUSE -> "MEDIA_PAUSE"
        Cmd.TTS_INIT -> "TTS_INIT"
        Cmd.TTS_DATA -> "TTS_DATA ${m.body.size}"
        Cmd.TTS_STOP -> "TTS_STOP"
        else -> "0x${m.type.toString(16)}"
    }

    @Test fun silenceBeforeMusicSendsNothing() {
        seq.onMedia(quiet, true, 0)
        assertTrue(out.isEmpty())
    }

    @Test fun musicStartsThenPausesAfterIdle() {
        seq.onMedia(loud, false, 0)
        assertEquals(listOf("MODULE ${Module.MUSIC}=1", "MEDIA_INIT", "MEDIA_DATA"), out)
        out.clear()
        seq.onMedia(quiet, true, 100)
        seq.tick(3_000)
        assertEquals(listOf("MEDIA_DATA"), out)
        seq.tick(3_100)
        assertEquals(listOf("MEDIA_DATA", "MEDIA_PAUSE", "MODULE ${Module.MUSIC}=0"), out)
        out.clear()
        seq.onMedia(loud, false, 4_000)
        assertEquals(listOf("MODULE ${Module.MUSIC}=1", "MEDIA_INIT", "MEDIA_DATA"), out)
    }

    @Test fun promptWaitsForNaviThenPrerollsAndStopsLate() {
        seq.onNavigation(navLoud, false, 0)
        assertEquals(listOf("MODULE ${Module.NAVI}=1"), out)
        out.clear()
        seq.tick(300)
        assertEquals("TTS_INIT", out.first())
        assertEquals(12_800, out.filter { it.startsWith("TTS_DATA") }.dropLast(1).sumOf { it.removePrefix("TTS_DATA ").toInt() })
        assertEquals("TTS_DATA 1280", out.last())
        out.clear()
        seq.onNavigation(navQuiet, true, 400)
        seq.tick(1_899)
        assertEquals(listOf("TTS_DATA 1280"), out)
        seq.tick(1_900)
        assertEquals(listOf("TTS_DATA 1280", "TTS_STOP", "MODULE ${Module.NAVI}=0"), out)
    }

    @Test fun musicIsNotPausedDuringAPrompt() {
        seq.onMedia(loud, false, 0)
        seq.onMedia(quiet, true, 10)
        seq.onNavigation(navLoud, false, 2_900)
        out.clear()
        seq.tick(4_000)
        assertTrue("MEDIA_PAUSE" !in out)
    }

    @Test fun silenceDetection() {
        assertTrue(AudioSequencer.isSilent(quiet))
        assertTrue(!AudioSequencer.isSilent(loud))
        assertTrue(AudioSequencer.isSilent(byteArrayOf(0x05, 0, 0xFB.toByte(), 0xFF.toByte())))
    }
}
