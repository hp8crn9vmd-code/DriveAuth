// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopSizeTest {
    @Test fun autoFollowsHeadUnit() =
        assertEquals(1024 to 768, DesktopSize.resolve(DesktopSize.Auto, 1024, 768))

    @Test fun autoFallsBackOnZeroRequest() =
        assertEquals(1280 to 720, DesktopSize.resolve(DesktopSize.Auto, 0, 0))

    @Test fun autoCapsAtEncoderLimit() =
        assertEquals(3840 to 1440, DesktopSize.resolve(DesktopSize.Auto, 7680, 2880))

    @Test fun fixedIgnoresHeadUnit() =
        assertEquals(1920 to 720, DesktopSize.resolve(DesktopSize.Fixed(1920, 720), 1024, 768))
}
