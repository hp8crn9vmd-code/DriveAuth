// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.DateFormat
import java.util.Date

/**
 * First car screen, drawn on DriveAuth's own private virtual display: clock, link facts and a touch test.
 * It needs no special permission. The full desktop with other apps comes with the privileged helper.
 */
class CarHome(context: Context, display: Display, private val facts: String) : Presentation(context, display) {
    private lateinit var clock: TextView
    private var taps = 0
    private val tick = object : Runnable {
        override fun run() {
            clock.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            clock.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (display.height / 20).coerceAtLeast(16)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(12, 18, 28))
            setPadding(pad, pad, pad, pad)
        }
        clock = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 56f
            gravity = Gravity.CENTER
        }
        val title = TextView(context).apply {
            text = "DriveAuth"
            setTextColor(Color.rgb(120, 200, 255))
            textSize = 28f
            gravity = Gravity.CENTER
        }
        val info = TextView(context).apply {
            text = facts
            setTextColor(Color.rgb(170, 180, 195))
            textSize = 16f
            gravity = Gravity.CENTER
        }
        val tap = Button(context).apply {
            text = "Touch test"
            textSize = 22f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = 24f
                setColor(Color.rgb(30, 90, 160))
            }
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnClickListener {
                taps++
                text = "Touch test: $taps"
            }
        }
        root.addView(clock)
        root.addView(title)
        root.addView(info)
        root.addView(tap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = pad
        })
        setContentView(root)
        tick.run()
    }

    override fun onStop() {
        clock.removeCallbacks(tick)
        super.onStop()
    }

    private var downTime = 0L

    /** Delivers a mapped head-unit touch to this screen. Call on the main thread. */
    fun inject(c: TouchMapper.Change) {
        val now = SystemClock.uptimeMillis()
        if (c.kind == TouchMapper.Kind.DOWN) downTime = now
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
        val ev = MotionEvent.obtain(downTime, now, action, n, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        window?.decorView?.dispatchTouchEvent(ev)
        ev.recycle()
    }
}
