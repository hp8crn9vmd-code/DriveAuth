// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import app.driveauth.Status
import app.driveauth.desktop.Privileged
import org.lsposed.hiddenapibypass.HiddenApiBypass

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
                    return DesktopScreen(context, surface, w, h, dpi)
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
class DesktopScreen(private val context: Context, surface: Surface, w: Int, h: Int, dpi: Int) : CarScreen {
    private val display: VirtualDisplay
    val displayId: Int
    private var downTime = 0L

    init {
        var flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
            FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL or FLAG_TRUSTED or FLAG_OWN_DISPLAY_GROUP
        if (Build.VERSION.SDK_INT >= 33) flags = flags or FLAG_ALWAYS_UNLOCKED
        if (Build.VERSION.SDK_INT >= 34) flags = flags or FLAG_OWN_FOCUS
        display = context.getSystemService(DisplayManager::class.java)
            .createVirtualDisplay("DriveAuth desktop", w, h, dpi, surface, flags)
            ?: throw IllegalStateException("no display")
        displayId = display.display.displayId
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
        inject(ev)
        ev.recycle()
    }

    override fun key(code: Int) {
        when (val t = CarKeys.map(code)) {
            CarKeys.Target.Home -> showLauncher()
            is CarKeys.Target.Media -> CarScreen.mediaKey(context, t.keyCode)
            is CarKeys.Target.Display -> {
                val now = SystemClock.uptimeMillis()
                inject(KeyEvent(now, now, KeyEvent.ACTION_DOWN, t.keyCode, 0))
                inject(KeyEvent(now, now, KeyEvent.ACTION_UP, t.keyCode, 0))
            }
            null -> Status.log("Key $code is not mapped.")
        }
    }

    private fun inject(ev: InputEvent) {
        val ui = Privileged.automation ?: return
        try {
            HiddenApiBypass.invoke(InputEvent::class.java, ev, "setDisplayId", displayId)
            ui.injectInputEvent(ev, false)
        } catch (e: Exception) {
            Status.log("Input injection failed: ${e.javaClass.simpleName}")
        }
    }

    override fun release() {
        if (current === this) current = null
        display.release()
    }

    companion object {
        // Hidden DisplayManager flags (values from the platform's public source).
        private const val FLAG_SUPPORTS_TOUCH = 1 shl 6
        private const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        private const val FLAG_TRUSTED = 1 shl 10
        private const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
        private const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
        private const val FLAG_OWN_FOCUS = 1 shl 14

        /** The desktop currently on the car, for the launcher to open apps on it. */
        @Volatile var current: DesktopScreen? = null
            private set
    }
}
