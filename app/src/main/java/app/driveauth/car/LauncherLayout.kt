// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import kotlin.math.roundToInt

/** Layout rules of the car launcher, free of Android types so they can be unit tested. */
object LauncherLayout {
    const val MIN_SPLIT = 0.35f
    const val MAX_SPLIT = 0.75f
    const val DEFAULT_SPLIT = 0.58f

    enum class DockEdge {
        LEFT, RIGHT;

        companion object {
            fun parse(value: String?): DockEdge = if (value == "right") RIGHT else LEFT
        }

        val key: String get() = name.lowercase()
    }

    /** What the right side of the home screen shows next to window 1. */
    enum class RightPane {
        MUSIC, WINDOW;

        companion object {
            fun parse(value: String?): RightPane = if (value == "window") WINDOW else MUSIC
        }

        val key: String get() = name.lowercase()
        fun toggled(): RightPane = if (this == MUSIC) WINDOW else MUSIC
    }

    /** Share of the row given to window 1, kept within the limits; a bad value gives the default. */
    fun clampSplit(ratio: Float): Float = if (ratio.isNaN()) DEFAULT_SPLIT else ratio.coerceIn(MIN_SPLIT, MAX_SPLIT)

    /** Widths of the two panes in a row of [total] px with a [gap] px handle between them. */
    fun paneWidths(total: Int, gap: Int, split: Float): Pair<Int, Int> {
        val usable = (total - gap).coerceAtLeast(0)
        val first = (usable * clampSplit(split)).roundToInt()
        return first to usable - first
    }

    /** Split ratio when the handle is dragged to [x] px from the row's left edge. */
    fun splitForHandle(x: Float, total: Int, gap: Int): Float {
        val usable = (total - gap).coerceAtLeast(1)
        return clampSplit((x - gap / 2f) / usable)
    }

    /** Swaps the apps of the two windows. */
    fun <T> swap(slots: Pair<T?, T?>): Pair<T?, T?> = slots.second to slots.first

    /** Whether [candidate] can go into window [slot] (1 or 2): one app cannot show in both windows. */
    fun <T> canAssign(slot: Int, candidate: T, slots: Pair<T?, T?>): Boolean {
        val other = if (slot == 1) slots.second else slots.first
        return other != candidate
    }

    /** "m:ss" or "h:mm:ss" for a media position in milliseconds. */
    fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
