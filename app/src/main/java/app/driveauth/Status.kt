// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth

import android.os.Handler
import android.os.Looper
import android.util.Log

/** Current link state for the phone UI, plus a short in-memory log. */
object Status {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    private val lines = ArrayDeque<String>()

    @Volatile var state: String = "Not connected to a car."
        private set

    fun set(text: String) {
        state = text
        log(text)
    }

    fun log(text: String) {
        Log.i("DriveAuth", text)
        synchronized(lines) {
            lines.addLast(text)
            while (lines.size > 200) lines.removeFirst()
        }
        main.post { listeners.toList().forEach { it() } }
    }

    fun recent(n: Int = 30): List<String> = synchronized(lines) { lines.toList().takeLast(n) }

    fun listen(l: () -> Unit) = main.post { listeners += l }
    fun unlisten(l: () -> Unit) = main.post { listeners -= l }
}
