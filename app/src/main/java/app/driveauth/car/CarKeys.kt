// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.view.KeyEvent

/** Maps CarLife hard-key codes to what DriveAuth does with them. */
object CarKeys {
    sealed interface Target {
        data object Home : Target
        /** A key delivered to the focused window on the car display. */
        data class Display(val keyCode: Int) : Target
        /** A media key delivered to the active media session. */
        data class Media(val keyCode: Int) : Target
    }

    fun map(code: Int): Target? = when (code) {
        0x01 -> Target.Home
        0x0E -> Target.Display(KeyEvent.KEYCODE_BACK)
        0x06 -> Target.Display(KeyEvent.KEYCODE_DPAD_DOWN) // knob turned forward
        0x07 -> Target.Display(KeyEvent.KEYCODE_DPAD_UP) // knob turned back
        0x14 -> Target.Display(KeyEvent.KEYCODE_ENTER)
        0x15 -> Target.Display(KeyEvent.KEYCODE_DPAD_LEFT)
        0x16 -> Target.Display(KeyEvent.KEYCODE_DPAD_RIGHT)
        0x17 -> Target.Display(KeyEvent.KEYCODE_DPAD_UP)
        0x18 -> Target.Display(KeyEvent.KEYCODE_DPAD_DOWN)
        0x10 -> Target.Media(KeyEvent.KEYCODE_MEDIA_NEXT)
        0x0F -> Target.Media(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        0x1F -> Target.Media(KeyEvent.KEYCODE_MEDIA_PLAY)
        0x20 -> Target.Media(KeyEvent.KEYCODE_MEDIA_PAUSE)
        else -> null
    }
}
