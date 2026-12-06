// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.link

import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import android.util.Log
import app.driveauth.carlife.FrameEncoder
import app.driveauth.carlife.FrameParser
import app.driveauth.carlife.Message
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * CarLife over a USB accessory (AOA). One reader thread feeds [FrameParser]; one writer thread drains [queue].
 * Each message goes out as two writes: the 8-byte outer header, then the inner message in chunks of at most 16 KiB,
 * because the phone's accessory driver and some head units work on transfer boundaries.
 */
class AccessoryLink(
    private val usb: UsbManager,
    private val accessory: UsbAccessory,
    private val onMessage: (Message) -> Unit,
    private val onClosed: (String) -> Unit,
) {
    val queue = SendQueue()
    private var pfd: ParcelFileDescriptor? = null
    @Volatile private var open = false

    fun start(): Boolean {
        val fd = usb.openAccessory(accessory) ?: return false
        pfd = fd
        open = true
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        Thread({ readLoop(input) }, "carlife-usb-read").start()
        Thread({ writeLoop(output) }, "carlife-usb-write").start()
        return true
    }

    fun send(m: Message) = queue.offerControl(m)

    private fun readLoop(input: FileInputStream) {
        val parser = FrameParser()
        val buf = ByteArray(CHUNK)
        try {
            while (open) {
                val n = input.read(buf)
                if (n < 0) throw IOException("end of stream")
                if (n > 0) parser.feed(buf, 0, n).forEach(onMessage)
            }
        } catch (e: Exception) {
            close("read: ${e.message}")
        }
    }

    private fun writeLoop(output: FileOutputStream) {
        try {
            while (open) {
                val m = queue.take() ?: break
                val (outer, inner) = FrameEncoder.encode(m)
                output.write(outer)
                var p = 0
                while (p < inner.size) {
                    val n = minOf(CHUNK, inner.size - p)
                    output.write(inner, p, n)
                    p += n
                }
            }
        } catch (e: Exception) {
            close("write: ${e.message}")
        }
    }

    fun close(reason: String) {
        synchronized(this) {
            if (!open) return
            open = false
        }
        Log.i(TAG, "link closed: $reason")
        queue.close()
        try {
            pfd?.close()
        } catch (_: IOException) {
        }
        onClosed(reason)
    }

    companion object {
        private const val TAG = "DriveAuth"
        const val CHUNK = 16 * 1024
    }
}
