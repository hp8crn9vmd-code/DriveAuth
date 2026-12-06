// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.desktop

import android.app.UiAutomation

/**
 * Shell-level access for this process. It exists only while DriveAuth runs under [DesktopInstrumentation],
 * started from the phone's own wireless debugging (or from a computer with adb).
 */
object Privileged {
    @Volatile var automation: UiAutomation? = null
        internal set

    val active: Boolean get() = automation != null

    /** The command that starts desktop access from an adb shell. [sleep] lets the calling session return first. */
    fun startCommand(packageName: String, sleepSeconds: Int = 1): String =
        "/system/bin/setsid /system/bin/nohup /system/bin/sh -c " +
            "'sleep $sleepSeconds; exec am instrument -w $packageName/${DesktopInstrumentation::class.java.name}' " +
            "</dev/null >/data/local/tmp/driveauth-desktop.log 2>&1 &"
}
