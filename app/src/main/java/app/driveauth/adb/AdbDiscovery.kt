// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper

/**
 * Finds this phone's wireless-debugging services over mDNS: the pairing port (shown while the "pair with code"
 * dialog is open) and the connect port. Only the phone's own addresses are reported. Main thread only.
 */
class AdbDiscovery(context: Context, private val onFound: (Kind, String, Int) -> Unit) {
    enum class Kind(val type: String) { PAIRING("_adb-tls-pairing._tcp"), CONNECT("_adb-tls-connect._tcp") }

    private val nsd = context.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<NsdManager.DiscoveryListener>()
    private var resolving = false
    private val queue = ArrayDeque<Pair<Kind, NsdServiceInfo>>()

    fun start() {
        stop()
        Kind.entries.forEach { kind ->
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    main.post {
                        queue.addLast(kind to serviceInfo)
                        resolveNext()
                    }
                }
            }
            listeners += l
            runCatching { nsd.discoverServices(kind.type, NsdManager.PROTOCOL_DNS_SD, l) }
        }
    }

    // NsdManager.resolveService allows one resolve at a time on older releases, so resolve in sequence.
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving) return
        val (kind, info) = queue.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                done()
            }
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                val host = serviceInfo.host?.hostAddress
                val port = serviceInfo.port
                main.post {
                    if (host != null && port in 1..65535 && PhoneAdb.isOwn(host)) onFound(kind, host, port)
                }
                done()
            }

            private fun done() {
                main.post {
                    resolving = false
                    resolveNext()
                }
            }
        })
    }

    fun stop() {
        listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }
        listeners.clear()
        queue.clear()
    }
}
