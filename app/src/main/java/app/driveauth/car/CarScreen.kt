// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import app.driveauth.Status
import app.driveauth.desktop.Privileged
import app.driveauth.desktop.TrustedDisplay

/** What the car sees. All calls on the main thread. */
interface CarScreen {
    fun touch(c: TouchMapper.Change)
    fun key(code: Int)
    fun release()

    companion object {
        /** The full desktop when desktop access is on, otherwise DriveAuth's own screen. */
        fun create(context: Context, surface: Surface, w: Int, h: Int, fps: Int): CarScreen {
            val dpi = (minOf(w, h) * 160 / 480).coerceIn(120, 320)
            if (Privileged.active) {
                try {
                    return DesktopScreen(context, surface, w, h, dpi, fps)
                } catch (e: Exception) {
                    Status.log("Desktop display refused (${e.javaClass.simpleName}: ${e.message}); using DriveAuth's own screen.")
                }
            }
            return OwnScreen(context, surface, w, h, dpi, "$w x $h at $fps fps")
        }

        internal fun mediaKey(context: Context, keyCode: Int) {
            val am = context.getSystemService(AudioManager::class.java)
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }

        internal fun motionEvent(c: TouchMapper.Change, downTime: Long, now: Long): MotionEvent {
            val action = when (c.kind) {
                TouchMapper.Kind.DOWN -> MotionEvent.ACTION_DOWN
                TouchMapper.Kind.MOVE -> MotionEvent.ACTION_MOVE
                TouchMapper.Kind.UP -> MotionEvent.ACTION_UP
                TouchMapper.Kind.CANCEL -> MotionEvent.ACTION_CANCEL
                TouchMapper.Kind.POINTER_DOWN ->
                    MotionEvent.ACTION_POINTER_DOWN or (c.index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                TouchMapper.Kind.POINTER_UP ->
                    MotionEvent.ACTION_POINTER_UP or (c.index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            }
            val n = c.xs.size
            val props = Array(n) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(n) { i -> MotionEvent.PointerCoords().apply { x = c.xs[i]; y = c.ys[i]; pressure = 1f; size = 1f } }
            return MotionEvent.obtain(downTime, now, action, n, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        }
    }
}

/** DriveAuth's own screen on a private display. Needs no permission; other apps cannot open here. */
class OwnScreen(private val context: Context, surface: Surface, w: Int, h: Int, dpi: Int, facts: String) : CarScreen {
    private val display: VirtualDisplay =
        context.getSystemService(DisplayManager::class.java).createVirtualDisplay("DriveAuth car", w, h, dpi, surface, 0)
    private val home = CarHome(context, display.display, facts).also { it.show() }

    override fun touch(c: TouchMapper.Change) = home.inject(c)

    override fun key(code: Int) {
        when (val t = CarKeys.map(code)) {
            is CarKeys.Target.Media -> CarScreen.mediaKey(context, t.keyCode)
            else -> Status.log("Key $code needs desktop access.")
        }
    }

    override fun release() {
        home.dismiss()
        display.release()
    }
}

/**
 * The car desktop: a trusted public display where the DriveAuth launcher and any app can run, with touch and keys
 * injected through the shell-level access from [Privileged].
 */
class DesktopScreen(private val context: Context, surface: Surface, w: Int, h: Int, dpi: Int, fps: Int) : CarScreen {
    private val display: VirtualDisplay = TrustedDisplay.create(context, "DriveAuth desktop", w, h, dpi, surface)
    val displayId: Int = display.display.displayId
    /** Short link facts for the launcher's status strip. */
    val summary = "$w\u00d7$h \u00b7 $fps fps"
    private var downTime = 0L

    init {
        Status.log("Desktop display $displayId ready ($w x $h, $dpi dpi).")
        current = this
        showLauncher()
    }

    fun showLauncher() = launch(
        Intent(context, CarLauncherActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
    )

    fun launch(intent: Intent) {
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle())
        } catch (e: Exception) {
            Status.log("Could not open on the car: ${e.message}")
        }
    }

    override fun touch(c: TouchMapper.Change) {
        val now = SystemClock.uptimeMillis()
        if (c.kind == TouchMapper.Kind.DOWN) downTime = now
        val ev = CarScreen.motionEvent(c, downTime, now)
        TrustedDisplay.inject(ev, displayId)
        ev.recycle()
    }

    override fun key(code: Int) {
        when (val t = CarKeys.map(code)) {
            CarKeys.Target.Home -> showLauncher()
            is CarKeys.Target.Media -> CarScreen.mediaKey(context, t.keyCode)
            is CarKeys.Target.Display -> {
                val now = SystemClock.uptimeMillis()
                TrustedDisplay.inject(KeyEvent(now, now, KeyEvent.ACTION_DOWN, t.keyCode, 0), displayId)
                TrustedDisplay.inject(KeyEvent(now, now, KeyEvent.ACTION_UP, t.keyCode, 0), displayId)
            }
            null -> Status.log("Key $code is not mapped.")
        }
    }

    override fun release() {
        if (current === this) current = null
        display.release()
    }

    companion object {
        /** The desktop currently on the car, for the launcher to open apps on it. */
        @Volatile var current: DesktopScreen? = null
            private set
    }
}
