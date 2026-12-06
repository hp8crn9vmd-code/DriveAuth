// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarKeysTest {
    @Test fun homeAndBack() {
        assertEquals(CarKeys.Target.Home, CarKeys.map(0x01))
        assertEquals(CarKeys.Target.Display(KeyEvent.KEYCODE_BACK), CarKeys.map(0x0E))
    }

    @Test fun seekKeysAreMedia() {
        assertEquals(CarKeys.Target.Media(KeyEvent.KEYCODE_MEDIA_NEXT), CarKeys.map(0x10))
        assertEquals(CarKeys.Target.Media(KeyEvent.KEYCODE_MEDIA_PREVIOUS), CarKeys.map(0x0F))
    }

    @Test fun unknownKey() = assertNull(CarKeys.map(0x2D))
}
