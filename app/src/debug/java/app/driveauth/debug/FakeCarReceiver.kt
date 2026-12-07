// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.driveauth.Status
import app.driveauth.car.CarScreen
import app.driveauth.car.TouchMapper
import java.io.File

/**
 * A fake car for emulator tests (debug builds only). The car screen is drawn into an ImageReader instead of the
 * video encoder, so everything from the launcher down runs as with a real head unit.
 *
 *   adb shell am broadcast -a app.driveauth.debug.FAKE_CAR --es cmd start [--ei w 1280 --ei h 720]
 *   adb shell am broadcast -a app.driveauth.debug.FAKE_CAR --es cmd tap --ei x 600 --ei y 300
 *   adb shell am broadcast -a app.driveauth.debug.FAKE_CAR --es cmd key --ei code 1
 *   adb shell am broadcast -a app.driveauth.debug.FAKE_CAR --es cmd shot   (writes files/fake-car.png)
 *   adb shell am broadcast -a app.driveauth.debug.FAKE_CAR --es cmd stop
 */
class FakeCarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val cmd = intent.getStringExtra("cmd") ?: return
        Log.i(TAG, "command $cmd")
        main.post {
            try {
                when (cmd) {
                    "start" -> start(app, intent.getIntExtra("w", 1280), intent.getIntExtra("h", 720))
                    "tap" -> tap(intent.getIntExtra("x", 0).toFloat(), intent.getIntExtra("y", 0).toFloat())
                    "key" -> screen?.key(intent.getIntExtra("code", 1))
                    "shot" -> shot(app)
                    "stop" -> stop()
                }
            } catch (e: Exception) {
                Log.e(TAG, "command $cmd failed", e)
            }
        }
    }

    private fun start(context: Context, w: Int, h: Int) {
        stop()
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ ir -> ir.acquireLatestImage()?.let { img -> keep(img) } }, main)
        reader = r
        screen = CarScreen.create(context, r.surface, w, h, 30)
        Status.log("Fake car started: $w x $h")
    }

    private fun keep(img: android.media.Image) {
        val plane = img.planes[0]
        val w = img.width
        val h = img.height
        val bmp = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(plane.buffer)
        img.close()
        last?.recycle()
        last = Bitmap.createBitmap(bmp, 0, 0, w, h).also { if (it !== bmp) bmp.recycle() }
    }

    private fun tap(x: Float, y: Float) {
        val s = screen ?: return
        s.touch(TouchMapper.Change(TouchMapper.Kind.DOWN, 0, listOf(x), listOf(y)))
        main.postDelayed({ s.touch(TouchMapper.Change(TouchMapper.Kind.UP, 0, listOf(x), listOf(y))) }, 80)
    }

    private fun shot(context: Context) {
        val bmp = last ?: run {
            Log.w(TAG, "no frame yet")
            return
        }
        // Half size JPEG keeps the test log small.
        val small = Bitmap.createScaledBitmap(bmp, bmp.width / 2, bmp.height / 2, true)
        File(context.filesDir, "fake-car.png").outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        small.recycle()
        Log.i(TAG, "frame saved ${bmp.width} x ${bmp.height}")
    }

    private fun stop() {
        screen?.release()
        screen = null
        reader?.close()
        reader = null
    }

    private companion object {
        const val TAG = "DriveAuthFakeCar"
        val main = Handler(Looper.getMainLooper())
        var screen: CarScreen? = null
        var reader: ImageReader? = null
        var last: Bitmap? = null
    }
}
