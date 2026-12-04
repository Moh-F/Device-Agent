// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Talks to this device's OWN adb daemon (port 5555) so the agent can run shell-user commands a normal app
 * is not allowed to (pm install/uninstall, settings put, input, screencap). Needs "ADB / network debugging"
 * on; the first connection shows "Allow debugging?" on the screen (tick "always allow").
 */
object DeviceShell {
    enum class State { UNKNOWN, CONNECTING, OK, NEEDS_ALLOW, BLOCKED, OFF }

    var state by mutableStateOf(State.UNKNOWN)
        private set
    var lastError by mutableStateOf("")
        private set

    private lateinit var app: Context
    private var conn: MiniAdb? = null
    private var host: String? = null
    private const val PORT = 5555

    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun hosts(): List<String> {
        val l = mutableListOf("127.0.0.1")
        runCatching {
            NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
                .filter { it is Inet4Address && !it.isLoopbackAddress }.mapNotNull { it.hostAddress }.forEach { l += it }
        }
        return l.distinct()
    }

    private fun log(m: String) = AppLog.i("adb", m)

    /**
     * Fire OS 6 never shows "Allow debugging?" for the agent's key and its adbd then refuses every client
     * (the computer too) until ADB debugging is switched off and on. So the agent never tries self-ADB there.
     */
    val amazon: Boolean get() = Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

    private fun open(): MiniAdb {
        if (amazon) {
            state = State.BLOCKED; lastError = "self-ADB is not used on Fire OS"
            throw Exception(lastError)
        }
        val keys = MiniAdb.loadKeys(app.filesDir)
        var last: Throwable? = null
        val order = listOfNotNull(host) + hosts()
        for (h in order.distinct()) {
            try {
                val c = MiniAdb.connect(h, PORT, keys, ::log)
                host = h
                return c
            } catch (t: Throwable) {
                last = t
                log("$h failed: $t")
            }
        }
        val why = last.toString()
        state = when {
            why.contains("ECONNREFUSED") || why.contains("Connection refused") -> State.OFF
            why.contains("authorisation") || why.contains("timed out", true) -> State.NEEDS_ALLOW
            else -> State.BLOCKED
        }
        lastError = why
        throw Exception(why, last)
    }

    @Synchronized
    private fun shared(): MiniAdb {
        conn?.let { if (!it.closed) return it }
        state = State.CONNECTING
        return open().also { conn = it; state = State.OK; lastError = "" }
    }

    @Synchronized
    fun reset() { conn?.close(); conn = null }

    /** Deletes the agent's ADB key so the next connection asks for authorisation again. */
    fun resetKey() { reset(); fastInput.close(); MiniAdb.deleteKeys(app.filesDir); state = State.UNKNOWN; AppLog.i("adb", "key reset") }

    private fun <T> withConn(block: (MiniAdb) -> T): T = try {
        block(shared())
    } catch (first: Throwable) {
        reset()
        if (state != State.OK) throw first
        block(shared())   // one retry: the old connection may have been dropped by adbd
    }

    /** Blocking. Returns (exitCode, output). Throws when ADB is not reachable. */
    fun shell(cmd: String): Pair<Int, String> = withConn { it.shell(cmd) }.also {
        AppLog.d("adb", "${cmd.take(120)} -> rc=${it.first}")
    }

    /** Raw stdout of an exec: service (no tty, binary safe), e.g. "screencap -p". */
    fun execBytes(cmd: String, maxOut: Int = 64 shl 20): ByteArray = withConn { it.open("exec:$cmd", maxOut = maxOut) }

    /**
     * Streams an APK of [size] bytes straight into the package manager on a separate connection, so other
     * requests are not blocked during a long upload. Returns the installer output ("Success" or the error).
     */
    fun install(apk: InputStream, size: Long, progress: (Long) -> Unit = {}): Pair<Boolean, String> {
        val c = synchronized(this) { open().also { state = State.OK } }
        try {
            val out = String(c.open("exec:cmd package install -r -S $size", apk, size, progress = progress), Charsets.UTF_8).trim()
            AppLog.i("adb", "install ($size bytes): $out")
            return out.contains("Success") to out
        } finally { c.close() }
    }

    /** Fast input over a second local ADB connection (see [Injector]); null when not possible here. */
    private val fastInput by lazy {
        FastInput(app.packageName, { synchronized(this) { open() } }) { AppLog.i("adb", it) }
    }

    /** Sends an `input ...` command through the long-running injector. False = use [shell]. */
    fun fastInput(cmd: String): Boolean {
        if (amazon || state != State.OK) return false
        val line = Cmd.injectLine(cmd) { android.view.KeyEvent.keyCodeFromString(it) } ?: return false
        return fastInput.send(line)
    }

    fun available(): Boolean = runCatching { shell("echo ok").first == 0 }.getOrDefault(false)
}
