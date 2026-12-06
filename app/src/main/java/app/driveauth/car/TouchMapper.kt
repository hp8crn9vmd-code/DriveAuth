// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import app.driveauth.carlife.TouchEvent

/**
 * Turns CarLife touch actions into pointer changes. CarLife carries at most two fingers: the low byte of the action
 * is the MotionEvent code and the high byte the finger index; finger 0 is (x, y), finger 1 is (x2, y2).
 * Events that make no sense in the current state (MOVE without DOWN, a third finger) are dropped.
 */
class TouchMapper {
    enum class Kind { DOWN, MOVE, UP, POINTER_DOWN, POINTER_UP, CANCEL }

    /** [xs]/[ys] list the fingers present for this change, finger 0 first; [index] is the finger that changed. */
    data class Change(val kind: Kind, val index: Int, val xs: List<Float>, val ys: List<Float>)

    private var down = false
    private var second = false
    private var x2 = 0
    private var y2 = 0

    fun map(e: TouchEvent): Change? {
        val code = e.action and 0xFF
        val index = ((e.action shr 8) and 0xFF).coerceIn(0, 1)
        if (e.x2 != 0 || e.y2 != 0) {
            x2 = e.x2
            y2 = e.y2
        }
        return when (code) {
            ACTION_DOWN -> {
                down = true
                second = false
                one(Kind.DOWN, e)
            }
            ACTION_MOVE -> when {
                !down -> null
                second -> two(Kind.MOVE, 0, e)
                else -> one(Kind.MOVE, e)
            }
            ACTION_UP -> if (!down) null else {
                val c = if (second) two(Kind.UP, 0, e) else one(Kind.UP, e)
                down = false
                second = false
                c
            }
            ACTION_POINTER_DOWN -> if (!down || second) null else {
                if (e.x2 == 0 && e.y2 == 0) {
                    x2 = e.x
                    y2 = e.y
                }
                second = true
                two(Kind.POINTER_DOWN, 1, e)
            }
            ACTION_POINTER_UP -> if (!second) null else {
                second = false
                two(Kind.POINTER_UP, index, e)
            }
            ACTION_CANCEL -> if (!down) null else {
                down = false
                second = false
                one(Kind.CANCEL, e)
            }
            else -> null
        }
    }

    private fun one(kind: Kind, e: TouchEvent) = Change(kind, 0, listOf(e.x.toFloat()), listOf(e.y.toFloat()))

    private fun two(kind: Kind, index: Int, e: TouchEvent) =
        Change(kind, index, listOf(e.x.toFloat(), x2.toFloat()), listOf(e.y.toFloat(), y2.toFloat()))

    private companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
        const val ACTION_CANCEL = 3
        const val ACTION_POINTER_DOWN = 5
        const val ACTION_POINTER_UP = 6
    }
}
