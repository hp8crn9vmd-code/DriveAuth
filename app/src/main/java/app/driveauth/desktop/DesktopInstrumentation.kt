// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.desktop

import android.app.Instrumentation
import android.app.UiAutomation
import android.os.Bundle
import app.driveauth.Status
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Started by `am instrument -w` from a shell. Android restarts DriveAuth under this instrumentation; it then adopts
 * the shell's permissions for the whole process and never finishes, so the access lasts until the process dies.
 */
class DesktopInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        try {
            HiddenApiBypass.addHiddenApiExemptions("")
            val ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.adoptShellPermissionIdentity()
            Privileged.automation = ui
            Status.set("Desktop access is active.")
        } catch (e: Throwable) {
            Status.set("Desktop access failed to start: ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
