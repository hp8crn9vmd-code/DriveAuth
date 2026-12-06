// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

/** Desktop size setting (SPEC 5.1). AUTO follows the size the head unit asks for. */
sealed interface DesktopSize {
    data object Auto : DesktopSize
    data class Fixed(val width: Int, val height: Int) : DesktopSize

    companion object {
        private const val MAX_EDGE = 3840

        /** Size to use for a head-unit request. A 0x0 request falls back to 1280x720. */
        fun resolve(setting: DesktopSize, huWidth: Int, huHeight: Int): Pair<Int, Int> = when (setting) {
            is Fixed -> setting.width to setting.height
            Auto -> if (huWidth <= 0 || huHeight <= 0) 1280 to 720 else fit(huWidth, huHeight)
        }

        private fun fit(w: Int, h: Int): Pair<Int, Int> {
            val scale = minOf(1.0, MAX_EDGE.toDouble() / maxOf(w, h))
            fun even(v: Double) = (v.toInt() / 2) * 2
            return even(w * scale) to even(h * scale)
        }
    }
}
