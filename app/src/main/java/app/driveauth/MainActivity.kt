// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.app.Activity
import android.graphics.Typeface
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var state: TextView
    private lateinit var log: TextView
    private val refresh = {
        state.text = Status.state
        log.text = Status.recent().joinToString("\n")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = TextView(this).apply { textSize = 20f }
        log = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            addView(state)
            addView(log)
        }
        setContentView(ScrollView(this).apply { addView(col) })
        // If the car is already plugged in when the app opens, start the session.
        getSystemService(UsbManager::class.java).accessoryList?.firstOrNull()?.let { acc ->
            if (getSystemService(UsbManager::class.java).hasPermission(acc)) CarLinkService.start(this, acc)
        }
    }

    override fun onStart() {
        super.onStart()
        Status.listen(refresh)
        refresh()
    }

    override fun onStop() {
        Status.unlisten(refresh)
        super.onStop()
    }
}
