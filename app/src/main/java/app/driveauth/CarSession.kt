// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.content.Context
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import app.driveauth.audio.CarAudio
import app.driveauth.audio.CarMic
import app.driveauth.car.CarScreen
import app.driveauth.car.TouchMapper
import app.driveauth.carlife.Action
import app.driveauth.carlife.Channel
import app.driveauth.carlife.Cmd
import app.driveauth.carlife.Handshake
import app.driveauth.carlife.Message
import app.driveauth.carlife.PhoneInfo
import app.driveauth.carlife.VideoInfo
import app.driveauth.desktop.Privileged
import app.driveauth.link.AccessoryLink
import app.driveauth.video.VideoEncoder

/**
 * One CarLife connection: the USB link, the handshake, the car display and its encoder.
 * Protocol work runs on one session thread; display and touch work on the main thread.
 */
class CarSession(
    private val context: Context,
    accessory: UsbAccessory,
    private val onEnded: () -> Unit,
) {
    private val thread = HandlerThread("carlife-session").apply { start() }
    private val session = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val handshake = Handshake(phoneInfo(), { DesktopSize.Auto }, ::screenOn)
    private val link = AccessoryLink(
        context.getSystemService(UsbManager::class.java), accessory,
        onMessage = { m -> session.post { onMessage(m) } },
        onClosed = { reason -> session.post { end(reason) } },
    )
    private val touch = TouchMapper()

    private var encoder: VideoEncoder? = null
    private var screen: CarScreen? = null
    private var audio: CarAudio? = null
    @Volatile private var mic: CarMic? = null
    private var micRequested = false
    @Volatile private var streaming = false
    @Volatile private var lastVideoAt = 0L
    private var ended = false

    fun start(): Boolean {
        if (!link.start()) {
            Status.set("Could not open the USB accessory.")
            return false
        }
        Status.set("Connected to the car. Waiting for the head unit...")
        session.postDelayed(keepalive, KEEPALIVE_MS)
        return true
    }

    private fun onMessage(m: Message) {
        if (ended) return
        for (a in handshake.onMessage(m)) when (a) {
            is Action.Send -> link.send(a.message)
            is Action.SendLater -> session.postDelayed({ if (!ended) link.send(a.message) }, a.delayMs)
            is Action.VideoConfigured -> configure(a.video, a.requested)
            Action.VideoStart -> {
                streaming = true
                encoder?.requestKeyFrame(withConfig = true)
                Status.set("Showing DriveAuth on the car screen.")
                if (Privileged.active && audio == null) {
                    audio = CarAudio(context, link::send, link.queue::offerAudio).also { it.start() }
                }
                if (Privileged.active && !micRequested && handshake.headUnitMic) {
                    micRequested = true
                    val m = CarMic(context, link::send)
                    main.post { if (!ended && m.start()) mic = m }
                }
            }
            Action.VideoPause -> {
                streaming = false
                Status.log("Head unit paused video.")
            }
            is Action.FrameRate -> Status.log("Head unit asked for ${a.fps} fps.")
            is Action.Touch -> touch.map(a.event)?.let { c -> main.post { screen?.touch(c) } }
            is Action.Key -> main.post { screen?.key(a.code) }
            is Action.MicData -> mic?.onData(a.pcm)
            is Action.FeatureConfig -> Status.log("Head unit features: ${a.values}")
            is Action.Note -> Status.log(a.text)
            Action.HeadUnitExit -> end("head unit exit")
        }
    }

    private fun configure(v: VideoInfo, requested: VideoInfo) {
        if (encoder != null) return
        Status.log("Head unit asked ${requested.width}x${requested.height}@${requested.fps}; using ${v.width}x${v.height}@${v.fps}.")
        val enc = VideoEncoder(v.width, v.height, v.fps, DEFAULT_BITRATE) { data, key -> onFrame(data, key) }
        enc.start()
        encoder = enc
        main.post {
            if (ended) return@post
            screen = CarScreen.create(context, enc.surface, v.width, v.height, v.fps)
        }
    }

    private fun onFrame(data: ByteArray, key: Boolean) {
        if (!streaming) return
        val m = Message(Channel.VIDEO, Cmd.VIDEO_DATA, data, time = (System.currentTimeMillis() / 1000).toInt())
        if (link.queue.offerVideo(m, key)) encoder?.requestKeyFrame()
        lastVideoAt = SystemClock.elapsedRealtime()
    }

    /** An empty video message keeps the head unit's link watchdog fed when no frame went out for a while. */
    private val keepalive = object : Runnable {
        override fun run() {
            if (ended) return
            if (streaming && SystemClock.elapsedRealtime() - lastVideoAt >= KEEPALIVE_MS) {
                link.send(Message(Channel.VIDEO, Cmd.VIDEO_DATA, ByteArray(0), (System.currentTimeMillis() / 1000).toInt()))
            }
            session.postDelayed(this, KEEPALIVE_MS)
        }
    }

    fun stop() = session.post { end("stopped") }

    private fun end(reason: String) {
        if (ended) return
        ended = true
        streaming = false
        audio?.stop()
        audio = null
        main.post {
            mic?.stop()
            mic = null
        }
        link.close(reason)
        main.post {
            screen?.release()
            screen = null
            encoder?.release()
            encoder = null
            Status.set("Disconnected ($reason).")
            thread.quitSafely()
            onEnded()
        }
    }

    private fun screenOn() = context.getSystemService(PowerManager::class.java).isInteractive

    private fun phoneInfo() = PhoneInfo(
        manufacturer = Build.MANUFACTURER, brand = Build.BRAND, model = Build.MODEL, device = Build.DEVICE,
        product = Build.PRODUCT, board = Build.BOARD, hardware = Build.HARDWARE, release = Build.VERSION.RELEASE,
        sdkInt = Build.VERSION.SDK_INT, buildId = Build.ID, fingerprint = Build.FINGERPRINT,
        incremental = Build.VERSION.INCREMENTAL,
    )

    companion object {
        const val KEEPALIVE_MS = 1000L
        const val DEFAULT_BITRATE = 4_000_000
    }
}
