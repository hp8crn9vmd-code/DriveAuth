// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.app.Activity
import android.os.Bundle

/** Receives USB_ACCESSORY_ATTACHED (which grants accessory permission), starts the service and closes. */
class UsbAttachActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CarLinkService.accessoryFrom(intent)?.let { CarLinkService.start(this, it) }
        finish()
    }
}
