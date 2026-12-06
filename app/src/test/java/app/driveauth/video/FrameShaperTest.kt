// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameShaperTest {
    private val sps = byteArrayOf(0, 0, 0, 1, 0x67, 1, 0, 0, 0, 1, 0x68, 2)
    private val idr = byteArrayOf(0, 0, 0, 1, 0x65, 9)
    private val p = byteArrayOf(0, 0, 0, 1, 0x41, 8)

    @Test fun nalTypes() = assertEquals(listOf(7, 8), AnnexB.nalTypes(sps))

    @Test fun threeByteStartCode() = assertEquals(listOf(5), AnnexB.nalTypes(byteArrayOf(0, 0, 1, 0x65, 0)))

    @Test fun firstKeyCarriesConfigThenBare() {
        val s = FrameShaper()
        s.onConfig(sps)
        assertNull(s.shape(p, false))
        assertArrayEquals(sps + idr, s.shape(idr, true))
        assertArrayEquals(p, s.shape(p, false))
        assertArrayEquals(idr, s.shape(idr, true))
    }

    @Test fun resetSendsConfigAgain() {
        val s = FrameShaper()
        s.onConfig(sps)
        s.shape(idr, true)
        s.reset()
        assertArrayEquals(sps + idr, s.shape(idr, true))
    }

    @Test fun inlineConfigIsNotDoubled() {
        val s = FrameShaper()
        s.onConfig(sps)
        assertArrayEquals(sps + idr, s.shape(sps + idr, true))
    }

    @Test fun everyKeyOption() {
        val s = FrameShaper(configOnEveryKey = true)
        s.onConfig(sps)
        s.shape(idr, true)
        assertArrayEquals(sps + idr, s.shape(idr, true))
    }
}
