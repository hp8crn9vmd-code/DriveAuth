// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.IBinder

/** Foreground service that owns the car session while the phone is plugged into the car. */
class CarLinkService : Service() {
    private var session: CarSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        val accessory = intent?.let { accessoryFrom(it) }
        if (accessory == null) {
            if (session == null) stopSelf()
            return START_NOT_STICKY
        }
        if (session == null) {
            val s = CarSession(this, accessory) {
                session = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            session = s
            if (!s.start()) {
                session = null
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        session?.stop()
        super.onDestroy()
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Car connection", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("DriveAuth")
            .setContentText("Connected to the car")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    companion object {
        private const val CHANNEL = "car"
        private const val NOTIFICATION_ID = 1

        @Suppress("DEPRECATION")
        fun accessoryFrom(intent: Intent): UsbAccessory? =
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
            else intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)

        fun start(context: Context, accessory: UsbAccessory) {
            context.startForegroundService(
                Intent(context, CarLinkService::class.java).putExtra(UsbManager.EXTRA_ACCESSORY, accessory),
            )
        }
    }
}
