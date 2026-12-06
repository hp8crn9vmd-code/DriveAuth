// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ProtoTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun videoInfoMatchesKnownBytes() =
        assertArrayEquals(hex("08 80 0A 10 D0 05 18 1E"), Bodies.video(VideoInfo(1280, 720, 30)))

    @Test fun roundTripVideo() = assertEquals(VideoInfo(1024, 768, 0), Bodies.parseVideo(hex("08 80 08 10 80 06 18 00")))

    @Test fun matchStatus() = assertArrayEquals(hex("08 01"), Bodies.versionMatch(true))

    @Test fun idleModulesForV2Is44Bytes() {
        val b = Bodies.idleModules(2)
        assertEquals(44, b.size)
        assertArrayEquals(hex("08 07 12 04 08 01 10 00"), b.copyOfRange(0, 8))
    }

    @Test fun subscribeDoneEchoesIds() =
        assertArrayEquals(hex("08 01 12 04 08 00 10 01"), Bodies.subscribeDone(hex("08 01 12 02 08 00"), setOf(0, 2)))

    @Test fun featureConfigParses() {
        val body = ProtoWriter().int(1, 2)
            .message(2, ProtoWriter().string(1, "VOICE_MIC").int(2, 1))
            .message(2, ProtoWriter().string(1, "FOCUS_UI").int(2, 0))
            .toByteArray()
        assertEquals(mapOf("VOICE_MIC" to 1, "FOCUS_UI" to 0), Bodies.parseFeatureConfig(body))
    }

    @Test fun touchWithSecondFinger() {
        val body = ProtoWriter().int(1, 261).int(2, 10).int(3, 20).int(4, 30).int(5, 40).toByteArray()
        assertEquals(TouchEvent(261, 10, 20, 30, 40), Bodies.parseTouch(body))
    }

    @Test fun readerSurvivesTruncation() = assertEquals(1, ProtoReader.int(hex("08 01 10"), 1))

    @Test fun newPhonesReportSdk29() {
        assertEquals(29, Bodies.reportedSdk(35))
        assertEquals(30, Bodies.reportedSdk(30))
    }
}
