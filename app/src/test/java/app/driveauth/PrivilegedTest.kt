// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import app.driveauth.desktop.Privileged
import org.junit.Assert.assertEquals
import org.junit.Test

class PrivilegedTest {
    @Test fun startCommandIsDetachedAndTargetsTheInstrumentation() = assertEquals(
        "/system/bin/setsid /system/bin/nohup /system/bin/sh -c " +
            "'sleep 1; exec am instrument -w app.driveauth/app.driveauth.desktop.DesktopInstrumentation' " +
            "</dev/null >/data/local/tmp/driveauth-desktop.log 2>&1 &",
        Privileged.startCommand("app.driveauth"),
    )
}
