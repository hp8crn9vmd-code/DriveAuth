// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.adb

import android.content.Context
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.cert.KadbCert
import kotlinx.coroutines.runBlocking
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AdbException(message: String) : Exception(message)

/**
 * ADB to this very phone over wireless debugging. Blocking calls; use a worker thread. Only the phone's own
 * addresses are accepted, so nothing here can reach another device.
 */
object PhoneAdb {
    private const val CLIENT_NAME = "DriveAuth"
    private var configured = false

    @Synchronized
    private fun configure(context: Context) {
        if (configured) return
        KadbCert.configure(AdbIdentity(context.applicationContext))
        KadbCert.ensureReady()
        configured = true
    }

    fun isPaired(context: Context) = AdbIdentity(context.applicationContext).exists()

    fun forget(context: Context) {
        runCatching { AdbIdentity(context.applicationContext).clear() }
        synchronized(this) { configured = false }
    }

    fun pair(context: Context, host: String, port: Int, code: String) {
        requireOwn(host)
        if (!code.matches(Regex("\\d{6}"))) throw AdbException("the pairing code has 6 digits")
        configure(context)
        // The library has no socket timeout for pairing; bound it here.
        val pool = Executors.newSingleThreadExecutor()
        try {
            pool.submit { runBlocking { Kadb.pair(host, port, code, CLIENT_NAME) } }.get(PAIR_TIMEOUT_S, TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            throw AdbException("pairing timed out")
        } catch (e: java.util.concurrent.ExecutionException) {
            throw AdbException("pairing failed (wrong code or the pairing dialog was closed)")
        } finally {
            pool.shutdownNow()
        }
    }

    /** Runs shell commands in one ADB session on the main wireless-debugging port. */
    fun <T> session(context: Context, host: String, port: Int, block: (Shell) -> T): T {
        requireOwn(host)
        configure(context)
        return try {
            Kadb.create(host, port, connectTimeout = 3_000, socketTimeout = 15_000).use { adb ->
                block(Shell { cmd -> adb.shell(cmd).let { ShellResult(it.exitCode, it.output) } })
            }
        } catch (e: AdbException) {
            throw e
        } catch (e: Exception) {
            throw AdbException("could not connect to wireless debugging (${e.javaClass.simpleName})")
        }
    }

    fun interface Shell {
        fun run(command: String): ShellResult
    }

    data class ShellResult(val exitCode: Int, val output: String)

    fun ownAddresses(): Set<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }
            .flatMap { it.inetAddresses.toList() }.filter { !it.isLoopbackAddress }.toSet()
    }.getOrDefault(emptySet())

    fun isOwn(host: String): Boolean {
        val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return addr.isLoopbackAddress || addr in ownAddresses()
    }

    /** Prefers IPv4: wireless debugging always listens there. */
    fun pickOwn(hosts: List<String>): String? =
        hosts.filter(::isOwn).sortedBy { if (runCatching { InetAddress.getByName(it) is Inet4Address }.getOrDefault(false)) 0 else 1 }
            .firstOrNull()

    private fun requireOwn(host: String) {
        if (!isOwn(host)) throw AdbException("wireless debugging was found on another device; ignoring it")
    }

    private const val PAIR_TIMEOUT_S = 20L
}
