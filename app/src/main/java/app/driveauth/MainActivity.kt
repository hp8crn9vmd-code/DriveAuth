// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.driveauth.desktop.ActivationService
import app.driveauth.desktop.Privileged

class MainActivity : Activity() {
    private lateinit var state: TextView
    private lateinit var access: TextView
    private lateinit var activate: Button
    private lateinit var log: TextView
    private val refresh = {
        state.text = Status.state
        access.text = if (Privileged.active) "Desktop access: on" else "Desktop access: off"
        activate.isEnabled = !Privileged.active
        log.text = Status.recent().joinToString("\n")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = TextView(this).apply { textSize = 20f }
        access = TextView(this).apply {
            textSize = 16f
            setPadding(0, 24, 0, 8)
        }
        activate = Button(this).apply {
            text = "Turn on desktop access"
            setOnClickListener { ActivationService.start(this@MainActivity) }
        }
        val help = TextView(this).apply {
            textSize = 13f
            text = "Desktop access lets the car screen run your other apps. It uses Wireless debugging on this phone: " +
                "tap the button, then open Settings > Developer options > Wireless debugging > Pair device with " +
                "pairing code, and type the code into the DriveAuth notification. Access lasts until the phone " +
                "restarts.\n\nFrom a computer instead:\nadb shell \"${Privileged.startCommand(packageName, 0)}\""
            setTextIsSelectable(true)
        }
        log = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, 24, 0, 0)
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            addView(state)
            addView(access)
            addView(activate)
            addView(help)
            addView(log)
        }
        setContentView(ScrollView(this).apply { addView(col) })
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        // If the car is already plugged in when the app opens, start the session.
        val usb = getSystemService(UsbManager::class.java)
        usb.accessoryList?.firstOrNull()?.let { if (usb.hasPermission(it)) CarLinkService.start(this, it) }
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
