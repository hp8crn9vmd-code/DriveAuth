// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.desktop

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.view.InputEvent
import android.view.Surface
import app.driveauth.Status
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Trusted public virtual displays that any app can run on, and input injection into them. Both need the
 * shell-level access from [Privileged].
 */
object TrustedDisplay {
    // Hidden DisplayManager flags (values from the platform's public source).
    private const val FLAG_SUPPORTS_TOUCH = 1 shl 6
    private const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
    private const val FLAG_TRUSTED = 1 shl 10
    private const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
    private const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
    private const val FLAG_OWN_FOCUS = 1 shl 14

    /**
     * Creates a display. [keepContent] leaves apps alive when the display goes away (they move to the phone's
     * screen); otherwise they are closed with it.
     */
    fun create(context: Context, name: String, w: Int, h: Int, dpi: Int, surface: Surface?, keepContent: Boolean = false): VirtualDisplay {
        var flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
            FLAG_SUPPORTS_TOUCH or FLAG_TRUSTED or FLAG_OWN_DISPLAY_GROUP
        if (!keepContent) flags = flags or FLAG_DESTROY_CONTENT_ON_REMOVAL
        if (Build.VERSION.SDK_INT >= 33) flags = flags or FLAG_ALWAYS_UNLOCKED
        if (Build.VERSION.SDK_INT >= 34) flags = flags or FLAG_OWN_FOCUS
        return context.getSystemService(DisplayManager::class.java)
            .createVirtualDisplay(name, w, h, dpi, surface, flags)
            ?: throw IllegalStateException("no display")
    }

    /** Delivers [ev] to [displayId]. Returns false without desktop access or when the system refuses. */
    fun inject(ev: InputEvent, displayId: Int): Boolean {
        val ui = Privileged.automation ?: return false
        return try {
            HiddenApiBypass.invoke(InputEvent::class.java, ev, "setDisplayId", displayId)
            ui.injectInputEvent(ev, false)
        } catch (e: Exception) {
            Status.log("Input injection failed: ${e.javaClass.simpleName}")
            false
        }
    }
}
