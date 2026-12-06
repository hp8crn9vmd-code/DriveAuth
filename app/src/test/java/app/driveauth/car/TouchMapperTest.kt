// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import app.driveauth.car.TouchMapper.Kind
import app.driveauth.carlife.TouchEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TouchMapperTest {
    private val m = TouchMapper()
    private fun t(action: Int, x: Int, y: Int, x2: Int = 0, y2: Int = 0) = TouchEvent(action, x, y, x2, y2)

    @Test fun singleTap() {
        assertEquals(Kind.DOWN, m.map(t(0, 10, 20))!!.kind)
        assertEquals(Kind.MOVE, m.map(t(2, 11, 21))!!.kind)
        val up = m.map(t(1, 12, 22))!!
        assertEquals(Kind.UP, up.kind)
        assertEquals(listOf(12f), up.xs)
    }

    @Test fun moveWithoutDownIsDropped() = assertNull(m.map(t(2, 1, 1)))

    @Test fun pinch() {
        m.map(t(0, 100, 100))
        val pd = m.map(t(261, 100, 100, 300, 300))!!
        assertEquals(Kind.POINTER_DOWN, pd.kind)
        assertEquals(1, pd.index)
        assertEquals(listOf(100f, 300f), pd.xs)
        assertEquals(listOf(90f, 310f), m.map(t(2, 90, 90, 310, 310))!!.xs)
        val pu = m.map(t(262, 90, 90))!!
        assertEquals(Kind.POINTER_UP, pu.kind)
        assertEquals(1, pu.index)
        assertEquals(listOf(90f, 310f), pu.xs)
        assertEquals(Kind.MOVE, m.map(t(2, 80, 80))!!.kind)
        assertEquals(1, m.map(t(1, 80, 80))!!.xs.size)
    }

    @Test fun thirdFingerIgnored() {
        m.map(t(0, 1, 1))
        m.map(t(261, 1, 1, 2, 2))
        assertNull(m.map(t(261, 1, 1, 3, 3)))
    }
}
