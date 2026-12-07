// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.driveauth.car.LauncherLayout
import app.driveauth.car.LauncherPrefs
import app.driveauth.desktop.ActivationService
import app.driveauth.desktop.Privileged
import app.driveauth.notify.CarNotificationListener

class MainActivity : Activity() {
    private lateinit var state: TextView
    private lateinit var access: TextView
    private lateinit var activate: Button
    private lateinit var log: TextView
    private lateinit var musicAccess: Button
    private lateinit var crash: TextView
    private lateinit var crashButtons: LinearLayout
    private val refresh = {
        state.text = Status.state
        access.text = if (Privileged.active) "Desktop access: on" else "Desktop access: off"
        activate.isEnabled = !Privileged.active
        musicAccess.text = if (CarNotificationListener.allowed(this)) "Music info on the car: allowed" else "Allow music info on the car"
        log.text = Status.recent().joinToString("\n")
        val report = CrashLog.read(this)
        crash.text = report?.let { "DriveAuth stopped last time. Please send a screenshot of this:\n\n$it" } ?: ""
        crash.visibility = if (report == null) android.view.View.GONE else android.view.View.VISIBLE
        crashButtons.visibility = crash.visibility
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
        musicAccess = Button(this).apply {
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        val prefs = LauncherPrefs(this)
        val dockRight = CheckBox(this).apply {
            text = "Car dock on the right"
            isChecked = prefs.dockEdge == LauncherLayout.DockEdge.RIGHT
            setOnCheckedChangeListener { _, on ->
                prefs.dockEdge = if (on) LauncherLayout.DockEdge.RIGHT else LauncherLayout.DockEdge.LEFT
            }
        }
        val launcherHelp = TextView(this).apply {
            textSize = 13f
            text = "Car launcher: music info uses notification access to read what is playing. " +
                "The dock side applies the next time the car screen starts."
        }
        log = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, 24, 0, 0)
        }
        crash = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(android.graphics.Color.rgb(255, 170, 120))
            setTextIsSelectable(true)
            setPadding(0, 0, 0, 16)
        }
        crashButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(this@MainActivity).apply {
                text = "Share crash report"
                setOnClickListener {
                    val text = CrashLog.read(this@MainActivity) ?: return@setOnClickListener
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share crash report"))
                }
            })
            addView(Button(this@MainActivity).apply {
                text = "Clear"
                setOnClickListener {
                    CrashLog.clear(this@MainActivity)
                    refresh()
                }
            })
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            addView(crash)
            addView(crashButtons)
            addView(state)
            addView(access)
            addView(activate)
            addView(help)
            addView(musicAccess)
            addView(dockRight)
            addView(launcherHelp)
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
