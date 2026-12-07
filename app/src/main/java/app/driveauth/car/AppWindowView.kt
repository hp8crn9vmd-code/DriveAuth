// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.display.VirtualDisplay
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import app.driveauth.Status
import app.driveauth.desktop.Privileged
import app.driveauth.desktop.TrustedDisplay

/**
 * One app window of the car launcher. The app runs on its own trusted display, drawn into this view's surface;
 * touches on the view are passed to that display. Needs desktop access; without it the window shows a hint.
 */
class AppWindowView(context: Context, private val name: String, private val onEmptyTap: () -> Unit) :
    FrameLayout(context), SurfaceHolder.Callback {

    private val surface = SurfaceView(context)
    private val hint = Ui.text(context, "", 15f, Ui.MUTED).apply {
        gravity = Gravity.CENTER
        maxLines = 3
    }
    private var display: VirtualDisplay? = null
    private var shown: ComponentName? = null

    /** The app this window shows; setting it opens the app here. */
    var app: ComponentName? = null
        set(value) {
            field = value
            refreshHint()
            launchIfReady()
        }

    init {
        background = Ui.shape(context, Ui.SURFACE, 16, outline = true)
        clipToOutline = true
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        surface.holder.addCallback(this)
        refreshHint()
    }

    private fun refreshHint() {
        val empty = app == null || display == null
        hint.visibility = if (empty) VISIBLE else GONE
        hint.text = when {
            !Privileged.active -> "Turn on desktop access on the phone to show apps here."
            app == null -> "Tap to choose an app for $name"
            else -> "Opening…"
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0 || !Privileged.active) return
        val dpi = resources.displayMetrics.densityDpi
        val d = display
        if (d == null) {
            try {
                // Apps stay alive when the window goes away, so the launcher can show them again.
                display = TrustedDisplay.create(context, "DriveAuth $name", width, height, dpi, holder.surface, keepContent = true)
            } catch (e: Exception) {
                Status.log("$name: display refused (${e.javaClass.simpleName}: ${e.message})")
                return
            }
        } else {
            d.resize(width, height, dpi)
            d.surface = holder.surface
        }
        launchIfReady()
        refreshHint()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        display?.release()
        display = null
        shown = null
        refreshHint()
    }

    private fun launchIfReady() {
        val d = display ?: return
        val target = app ?: return
        if (target == shown) return
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(target)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(d.display.displayId).toBundle())
            shown = target
        } catch (e: Exception) {
            Status.log("$name: could not open ${target.packageName}: ${e.message}")
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = true

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val d = display
        if (d == null || app == null) {
            if (ev.actionMasked == MotionEvent.ACTION_UP) onEmptyTap()
            return true
        }
        // The event is already in this view's coordinates, which are the window display's coordinates.
        val copy = MotionEvent.obtain(ev)
        TrustedDisplay.inject(copy, d.display.displayId)
        copy.recycle()
        return true
    }

    /** Closes the window's display; its app moves back to the phone screen. */
    fun close() {
        display?.release()
        display = null
        shown = null
    }
}
