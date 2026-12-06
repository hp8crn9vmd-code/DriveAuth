// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.desktop

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import app.driveauth.Status
import app.driveauth.adb.AdbDiscovery
import app.driveauth.adb.AdbException
import app.driveauth.adb.PhoneAdb
import java.util.concurrent.Executors

/**
 * Turns on desktop access from the phone itself:
 * 1. finds the wireless-debugging pairing dialog and asks for its code in a notification (first time only);
 * 2. pairs, finds the connect port, checks the shell;
 * 3. starts [DesktopInstrumentation]. That restarts DriveAuth, which ends this service.
 */
class ActivationService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var discovery: AdbDiscovery? = null
    private var pairing: Pair<String, Int>? = null
    private var connect: Pair<String, Int>? = null
    private var stage = Stage.IDLE

    private enum class Stage { IDLE, WAIT_PAIRING, WAIT_CODE, PAIRING, WAIT_CONNECT, STARTING }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CODE -> RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()?.trim()
                ?.let(::onCode)
            ACTION_CANCEL -> finish("Activation cancelled.")
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        if (stage != Stage.IDLE) return
        notify("Looking for wireless debugging...", withCode = false)
        stage = if (PhoneAdb.isPaired(this)) Stage.WAIT_CONNECT else Stage.WAIT_PAIRING
        Status.set(
            if (stage == Stage.WAIT_PAIRING) {
                "Open Settings > Developer options > Wireless debugging > Pair device with pairing code."
            } else {
                "Turn on Wireless debugging in Developer options."
            },
        )
        discovery = AdbDiscovery(this, ::onFound).also { it.start() }
        main.postDelayed({ if (stage != Stage.STARTING && stage != Stage.IDLE) finish("Activation timed out. Try again.") }, TIMEOUT_MS)
    }

    private fun onFound(kind: AdbDiscovery.Kind, host: String, port: Int) {
        when (kind) {
            AdbDiscovery.Kind.PAIRING -> if (stage == Stage.WAIT_PAIRING) {
                pairing = host to port
                stage = Stage.WAIT_CODE
                Status.set("Enter the 6-digit pairing code in the DriveAuth notification.")
                notify("Enter the 6-digit code shown in the pairing dialog", withCode = true)
            }
            AdbDiscovery.Kind.CONNECT -> {
                connect = host to port
                if (stage == Stage.WAIT_CONNECT) startDesktop()
            }
        }
    }

    private fun onCode(code: String) {
        val target = pairing ?: return
        if (stage != Stage.WAIT_CODE) return
        stage = Stage.PAIRING
        notify("Pairing...", withCode = false)
        worker.execute {
            try {
                PhoneAdb.pair(this, target.first, target.second, code)
                main.post {
                    Status.set("Paired. Connecting...")
                    stage = Stage.WAIT_CONNECT
                    if (connect != null) startDesktop()
                }
            } catch (e: AdbException) {
                main.post {
                    stage = Stage.WAIT_CODE
                    Status.set("Pairing failed: ${e.message}")
                    notify("Pairing failed. Enter the code again", withCode = true)
                }
            }
        }
    }

    private fun startDesktop() {
        val (host, port) = connect ?: return
        stage = Stage.STARTING
        notify("Starting desktop access...", withCode = false)
        worker.execute {
            try {
                PhoneAdb.session(this, host, port) { sh ->
                    val uid = sh.run("id -u").output.trim()
                    if (uid != "2000") throw AdbException("unexpected shell user $uid")
                    sh.run(Privileged.startCommand(packageName))
                }
                main.post { Status.set("Restarting DriveAuth with desktop access...") }
            } catch (e: AdbException) {
                main.post {
                    if (e.message?.contains("pairing", true) == true || !PhoneAdb.isPaired(this)) PhoneAdb.forget(this)
                    finish("Could not start desktop access: ${e.message}")
                }
            }
        }
    }

    private fun finish(message: String) {
        Status.set(message)
        stage = Stage.IDLE
        discovery?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        discovery?.stop()
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun notify(text: String, withCode: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Desktop activation", NotificationManager.IMPORTANCE_HIGH))
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("DriveAuth activation")
            .setContentText(text)
            .setOnlyAlertOnce(!withCode)
            .addAction(Notification.Action.Builder(null, "Cancel", servicePending(ACTION_CANCEL, 2, false)).build())
        if (withCode) {
            val input = RemoteInput.Builder(KEY_CODE).setLabel("Pairing code").build()
            b.addAction(Notification.Action.Builder(null, "Enter code", servicePending(ACTION_CODE, 1, true)).addRemoteInput(input).build())
        }
        startForeground(NOTIFICATION_ID, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    }

    private fun servicePending(action: String, code: Int, mutable: Boolean) = PendingIntent.getService(
        this, code, Intent(this, ActivationService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val CHANNEL = "activation"
        private const val NOTIFICATION_ID = 2
        private const val KEY_CODE = "code"
        private const val ACTION_CODE = "app.driveauth.activation.CODE"
        private const val ACTION_CANCEL = "app.driveauth.activation.CANCEL"
        private const val TIMEOUT_MS = 5 * 60_000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ActivationService::class.java))
        }
    }
}
