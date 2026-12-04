// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Remote control through another device ("relay"), for devices that block both accessibility services and
 * self-ADB (Fire OS 6). The relay is a Device Agent on another Android device in the same home; it opens a
 * network ADB connection to the target (port 5555) and runs only the agent's own `input` commands there.
 *
 * Target side: setting "relay" = the relay agent's link (http://ip:8765/?token=...). [send] posts every input
 * command there. Relay side: [run] (POST /api/relay). The target shows "Allow debugging?" once for the relay.
 */
object Relay {
    private lateinit var app: Context
    private val conns = HashMap<String, MiniAdb>()
    private val fast = HashMap<String, FastInput>()

    fun init(ctx: Context) { app = ctx.applicationContext }

    fun configured(): Boolean = Cmd.relayLink(Settings.str("relay")) != null

    // ------------------------------------------------------------ relay side

    @Synchronized
    private fun conn(host: String, port: Int): MiniAdb {
        val k = "$host:$port"
        conns[k]?.let { if (!it.closed) return it }
        val c = MiniAdb.connect(host, port, MiniAdb.loadKeys(app.filesDir)) { AppLog.i("relay", it) }
        conns[k] = c
        AppLog.i("relay", "connected to $k")
        return c
    }

    @Synchronized
    private fun drop(host: String, port: Int) { conns.remove("$host:$port")?.close() }

    @Synchronized
    private fun fastFor(host: String, port: Int): FastInput = fast.getOrPut("$host:$port") {
        FastInput(app.packageName, {
            drop(host, port)   // Fire OS adbd serves one client at a time: the injector gets the only connection
            MiniAdb.connect(host, port, MiniAdb.loadKeys(app.filesDir)) { AppLog.i("relay", it) }
        }) { AppLog.i("relay", "$host: $it") }
    }

    /** Runs one validated input command on [target] over network ADB. One retry on a dropped connection. */
    fun run(target: String, cmd: String): Pair<Int, String> {
        val (host, port) = Cmd.relayTarget(target) ?: throw IllegalArgumentException("target must be a private or Tailscale IPv4")
        require(cmd == "echo ok" || Cmd.relayCommandOk(cmd)) { "only input commands are relayed" }
        // fast path: one long-running injector on the target instead of a new `input` process per key
        val f = fastFor(host, port)
        val line = if (cmd == "echo ok") "p" else Cmd.injectLine(cmd) { android.view.KeyEvent.keyCodeFromString(it) }
        if (line != null && f.send(line)) return 0 to "ok (fast)"
        f.close()
        return try {
            conn(host, port).shell(cmd)
        } catch (first: Throwable) {
            drop(host, port)
            try { conn(host, port).shell(cmd) } catch (e: Throwable) { drop(host, port); throw e }
        }
    }

    // ------------------------------------------------------------ target side

    @Volatile var lastError = ""
        private set

    /** Sends [cmd] to the configured relay with this device's LAN address as target. Null when no relay is set. */
    fun send(cmd: String): Control.Result? {
        val (base, token) = Cmd.relayLink(Settings.str("relay")) ?: return null
        val me = LanServer.lanIp() ?: return Control.Result(false, "relay", "no LAN address")
        return try {
            val c = URL("$base/api/relay?token=$token").openConnection() as HttpURLConnection
            // the first command after a new key waits for "Allow debugging?" on this screen (relay waits up to 40 s)
            c.connectTimeout = 3_000; c.readTimeout = 45_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("target", me).put("cmd", cmd).toString().toByteArray()) }
            val code = c.responseCode
            val body = (if (code < 400) c.inputStream else c.errorStream)?.use { String(it.readBytes()) }.orEmpty()
            c.disconnect()
            val o = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
            lastError = if (code == 200) "" else "relay -> this device (network ADB): " + o.optString("error", "HTTP $code")
            Control.Result(code == 200 && o.optBoolean("ok"), "relay", lastError)
        } catch (e: Exception) {
            lastError = "this device -> relay agent ($base): $e"
            AppLog.w("relay", lastError)
            Control.Result(false, "relay", lastError)
        }
    }
}
