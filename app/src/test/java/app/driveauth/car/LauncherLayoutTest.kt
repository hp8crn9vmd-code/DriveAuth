// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import app.driveauth.car.LauncherLayout.DockEdge
import app.driveauth.car.LauncherLayout.RightPane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLayoutTest {
    @Test fun splitIsClamped() {
        assertEquals(0.35f, LauncherLayout.clampSplit(0.1f))
        assertEquals(0.75f, LauncherLayout.clampSplit(0.9f))
        assertEquals(0.5f, LauncherLayout.clampSplit(0.5f))
        assertEquals(LauncherLayout.DEFAULT_SPLIT, LauncherLayout.clampSplit(Float.NaN))
    }

    @Test fun paneWidthsFillTheRow() {
        val (a, b) = LauncherLayout.paneWidths(1000, 20, 0.5f)
        assertEquals(490, a)
        assertEquals(490, b)
        val (c, d) = LauncherLayout.paneWidths(1001, 20, 0.58f)
        assertEquals(981, c + d)
    }

    @Test fun paneWidthsOfAnEmptyRow() = assertEquals(0 to 0, LauncherLayout.paneWidths(10, 20, 0.5f))

    @Test fun handleDragGivesTheRatio() {
        assertEquals(0.5f, LauncherLayout.splitForHandle(500f, 1000, 20), 0.001f)
        assertEquals(0.35f, LauncherLayout.splitForHandle(0f, 1000, 20))
        assertEquals(0.75f, LauncherLayout.splitForHandle(1000f, 1000, 20))
    }

    @Test fun dockEdge() {
        assertEquals(DockEdge.RIGHT, DockEdge.parse("right"))
        assertEquals(DockEdge.LEFT, DockEdge.parse(null))
        assertEquals(DockEdge.LEFT, DockEdge.parse("top"))
        assertEquals("right", DockEdge.RIGHT.key)
    }

    @Test fun rightPane() {
        assertEquals(RightPane.MUSIC, RightPane.parse(null))
        assertEquals(RightPane.WINDOW, RightPane.parse("window"))
        assertEquals(RightPane.WINDOW, RightPane.MUSIC.toggled())
        assertEquals(RightPane.MUSIC, RightPane.WINDOW.toggled())
    }

    @Test fun oneAppPerWindow() {
        val slots = "maps" to "music"
        assertFalse(LauncherLayout.canAssign(1, "music", slots))
        assertTrue(LauncherLayout.canAssign(2, "music", slots))
        assertTrue(LauncherLayout.canAssign(1, "phone", slots))
        assertTrue(LauncherLayout.canAssign(2, "maps", null to null))
        assertEquals("music" to "maps", LauncherLayout.swap(slots))
    }

    @Test fun durations() {
        assertEquals("0:00", LauncherLayout.duration(-5))
        assertEquals("1:24", LauncherLayout.duration(84_000))
        assertEquals("1:02:03", LauncherLayout.duration(3_723_000))
    }
}
