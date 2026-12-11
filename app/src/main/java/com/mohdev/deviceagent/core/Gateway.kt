// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL

/**
 * Tailscale gateway for a device that cannot run Tailscale itself (Fire TV Stick on Fire OS 6 = Android 7.1;
 * the Tailscale app needs Android 8+). This agent (on a device WITH Tailscale, e.g. the Google TV) forwards
 * port [PORT] to the other agent in the home, byte for byte (panel, API, live view WebSocket).
 *
 * Setting "gateway" = the other agent's link (http://192.168.x.y:8765/?token=...). Only Tailscale peers
 * (100.64.0.0/10) may connect; the other agent still checks its own token, end to end.
 */
object Gateway {
    const val PORT = 8766
    private var server: ServerSocket? = null
    @Volatile private var target: Pair<String, Int>? = null
    @Volatile var token = ""
        private set

    /** Parsed target of the setting, or null when it is empty or invalid. */
    fun parse(link: String?): Triple<String, Int, String>? {
        val (base, tok) = Cmd.relayLink(link) ?: return null
        val u = runCatching { URL(base) }.getOrNull() ?: return null
        val (host, port) = Cmd.relayTarget("${u.host}:${if (u.port > 0) u.port else 8765}") ?: return null
        return Triple(host, port, tok)
    }

    /** Link that opens the other device's panel from anywhere, or "" when the gateway is off or there is no Tailscale. */
    fun outsideUrl(tailscaleIp: String?): String =
        if (server != null && target != null && tailscaleIp != null) "http://$tailscaleIp:$PORT/?token=$token" else ""

    @Synchronized
    fun sync() {
        if (Share.isPaused()) { stop(); return }   // "stop all sharing" (core/Share.kt)
        val t = parse(Settings.str("gateway"))
        target = t?.let { it.first to it.second }
        token = t?.third ?: ""
        if (t == null) { stop(); return }
        if (server != null) return
        val s = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } }
            .getOrElse { AppLog.w("gateway", "port $PORT busy: $it"); return }
        server = s
        AppLog.i("gateway", "forwarding :$PORT to ${t.first}:${t.second} for Tailscale peers")
        Thread({ accept(s) }, "gateway").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun stop() { runCatching { server?.close() }; server = null }

    private fun accept(s: ServerSocket) {
        while (!s.isClosed) {
            val c = runCatching { s.accept() }.getOrNull() ?: break
            val peer = c.inetAddress.address
            val t = target
            if (t == null || !(Cmd.isTailscale(peer) || c.inetAddress.isLoopbackAddress)) { runCatching { c.close() }; continue }
            Thread({ pipe(c, t) }, "gateway-conn").apply { isDaemon = true }.start()
        }
    }

    private fun pipe(c: Socket, t: Pair<String, Int>) {
        val up = Socket()
        try {
            up.connect(InetSocketAddress(t.first, t.second), 4000)
            c.tcpNoDelay = true; up.tcpNoDelay = true
            val a = Thread({ copy(c.getInputStream(), up.getOutputStream()); runCatching { up.shutdownOutput() } }, "gw-up").apply { isDaemon = true; start() }
            copy(up.getInputStream(), c.getOutputStream())
            runCatching { c.shutdownOutput() }
            a.join(5_000)
        } catch (e: Exception) {
            AppLog.w("gateway", "to ${t.first}:${t.second}: $e")
        } finally {
            runCatching { up.close() }; runCatching { c.close() }
        }
    }

    private fun copy(i: InputStream, o: OutputStream) {
        val b = ByteArray(32 * 1024)
        runCatching { while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); o.flush() } }
    }
}
