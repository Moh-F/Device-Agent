// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Samsung Smart TV (Tizen, 2016+) through its built-in network remote: WebSocket on port 8001 (ws) or 8002 (wss).
 * Any agent in the home (e.g. the always-on Google TV) can act as the bridge, so the browser panel controls the TV
 * like its own remote: keys, sources/HDMI, volume, apps. With Anynet+ (HDMI-CEC) on, arrows/OK/back/play also
 * reach the device that is shown on the active HDMI input. The TV asks "Allow Device Agent?" once.
 * There is no screen picture: Samsung offers no screen-capture API to other devices.
 */
object SamsungTv {
    private lateinit var prefs: SharedPreferences
    private var sock: Socket? = null
    private var out: OutputStream? = null
    @Volatile private var alive = false
    private val wlock = Any()
    private val events = ConcurrentHashMap<String, LinkedBlockingQueue<JSONObject>>()

    @Volatile var lastError = ""
        private set
    @Volatile var port = 0
        private set

    fun init(ctx: Context) { prefs = ctx.applicationContext.getSharedPreferences("samsung", Context.MODE_PRIVATE) }

    /** The TV's address from the setting "samsungTv" (private or Tailscale IPv4 only). */
    fun host(): String? = Cmd.relayTarget(Settings.str("samsungTv").substringBefore(':'))?.first

    fun configured() = host() != null

    // ---------------------------------------------------------------- connection

    @Synchronized
    private fun ensure(): OutputStream {
        out?.let { if (alive) return it }
        val h = host() ?: throw IllegalStateException("Samsung TV address is not set (agent setting \"Samsung TV\")")
        var last: Exception? = null
        for (p in listOf(8001, 8002)) {
            try { return open(h, p) } catch (e: Exception) { last = e; AppLog.w("samsung", "$h:$p: $e") }
        }
        lastError = last?.message ?: "not reachable"
        throw Exception(lastError, last)
    }

    /** Self-signed certificate of the TV on port 8002 (LAN only, address checked by [host]). */
    private fun tls(): javax.net.ssl.SSLSocketFactory {
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }.socketFactory
    }

    private fun open(h: String, p: Int): OutputStream {
        val plain = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress(h, p), 3000) }
        val s: Socket = if (p == 8002) tls().createSocket(plain, h, p, true) else plain
        try {
            s.soTimeout = 35_000   // first time: the TV shows "Allow?" and waits for the remote
            val input = BufferedInputStream(s.getInputStream())
            val o = BufferedOutputStream(s.getOutputStream())
            val name = Cmd.base64("Device Agent".toByteArray())
            val token = prefs.getString("token_$h", "").orEmpty()
            val path = "/api/v2/channels/samsung.remote.control?name=$name" + (if (token.isNotEmpty()) "&token=$token" else "")
            Ws.clientHandshake(o, input, "$h:$p", path)
            val first = Ws.read(input) ?: throw Exception("TV closed the connection")
            val m = JSONObject(String(first.payload, Charsets.UTF_8))
            when (m.optString("event")) {
                "ms.channel.connect" -> m.optJSONObject("data")?.optString("token")?.takeIf { it.isNotEmpty() }
                    ?.let { prefs.edit().putString("token_$h", it).apply() }
                "ms.channel.unauthorized" -> throw Exception("the TV refused the agent: allow \"Device Agent\" on the TV (Settings > General > External Device Manager > Device Connection Manager > Device List)")
                "ms.channel.timeOut" -> throw Exception("nobody answered \"Allow?\" on the TV, try again and press Allow")
                else -> throw Exception("unexpected answer: ${m.optString("event")}")
            }
            s.soTimeout = 0
            sock = s; out = o; alive = true; port = p; lastError = ""
            AppLog.i("samsung", "connected to $h:$p")
            Thread({ readLoop(s, input) }, "samsung-tv").apply { isDaemon = true }.start()
            return o
        } catch (e: Exception) { runCatching { s.close() }; throw e }
    }

    private fun readLoop(s: Socket, input: BufferedInputStream) {
        try {
            while (alive && sock === s) {
                val f = Ws.read(input) ?: break
                when (f.opcode) {
                    Ws.CLOSE -> break
                    Ws.PING -> synchronized(wlock) { out?.let { Ws.writeMasked(it, Ws.PONG, f.payload) } }
                    Ws.TEXT -> runCatching { JSONObject(String(f.payload, Charsets.UTF_8)) }.getOrNull()?.let { m ->
                        events[m.optString("event")]?.offer(m)
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            if (sock === s) { alive = false; out = null; sock = null }
            runCatching { s.close() }
            AppLog.i("samsung", "connection closed")
        }
    }

    private fun send(o: JSONObject) {
        repeat(2) { attempt ->
            val w = ensure()
            try { synchronized(wlock) { Ws.writeMasked(w, Ws.TEXT, o.toString().toByteArray()) }; return }
            catch (e: Exception) { synchronized(this) { alive = false; runCatching { sock?.close() }; sock = null; out = null }; if (attempt == 1) throw e }
        }
    }

    @Synchronized
    fun disconnect() { alive = false; runCatching { sock?.close() }; sock = null; out = null }

    // ---------------------------------------------------------------- actions

    /** One remote key, e.g. KEY_UP, KEY_ENTER, KEY_RETURN, KEY_HDMI1, KEY_SOURCE, KEY_VOLUP. [hold] = long press. */
    fun key(k: String, hold: Boolean = false) {
        require(Cmd.validSamsungKey(k)) { "bad key" }
        fun cmd(c: String) = JSONObject().put("method", "ms.remote.control").put("params", JSONObject()
            .put("Cmd", c).put("DataOfCmd", k).put("Option", "false").put("TypeOfRemote", "SendRemoteKey"))
        if (!hold) { send(cmd("Click")); return }
        send(cmd("Press")); Thread.sleep(1000); send(cmd("Release"))
    }

    /** Text into the TV's on-screen keyboard (only while a text field is open on the TV). */
    fun text(t: String) = send(JSONObject().put("method", "ms.remote.control").put("params", JSONObject()
        .put("Cmd", Cmd.base64(t.take(500).toByteArray())).put("DataOfCmd", "base64").put("TypeOfRemote", "SendInputString")))

    private fun emit(event: String, data: JSONObject? = null) = send(JSONObject().put("method", "ms.channel.emit")
        .put("params", JSONObject().put("event", event).put("to", "host").apply { if (data != null) put("data", data) }))

    /** Installed apps: [{appId, name}]. */
    fun apps(): JSONArray {
        val q = LinkedBlockingQueue<JSONObject>()
        events["ed.installedApp.get"] = q
        try {
            emit("ed.installedApp.get")
            val m = q.poll(6, TimeUnit.SECONDS) ?: throw Exception("the TV did not send its app list")
            val src = m.optJSONObject("data")?.optJSONArray("data") ?: JSONArray()
            val res = JSONArray()
            for (i in 0 until src.length()) src.optJSONObject(i)?.let { a -> res.put(JSONObject().put("appId", a.optString("appId")).put("name", a.optString("name"))) }
            return res
        } finally { events.remove("ed.installedApp.get") }
    }

    fun launch(appId: String) {
        require(Cmd.validSamsungApp(appId)) { "bad app id" }
        val h = host() ?: throw IllegalStateException("Samsung TV address is not set")
        val ok = runCatching {
            val c = URL("http://$h:8001/api/v2/applications/$appId").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 3000; c.readTimeout = 5000
            val code = c.responseCode; c.disconnect(); code in 200..299
        }.getOrDefault(false)
        if (!ok) emit("ed.apps.launch", JSONObject().put("appId", appId).put("action_type", "DEEP_LINK"))
    }

    /** Device info from the TV's REST API (name, model, power state); remembers the MAC for power-on. */
    fun info(): JSONObject {
        val h = host() ?: return JSONObject().put("configured", false)
        val o = JSONObject().put("configured", true).put("ip", h).put("connected", alive).put("port", port).put("error", lastError)
            .put("canWake", !prefs.getString("mac_$h", "").isNullOrEmpty())
        runCatching {
            val c = URL("http://$h:8001/api/v2/").openConnection() as HttpURLConnection
            c.connectTimeout = 2000; c.readTimeout = 3000
            val body = c.inputStream.use { String(it.readBytes()) }; c.disconnect()
            val d = JSONObject(body).optJSONObject("device") ?: JSONObject()
            d.optString("wifiMac").takeIf { Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$").matches(it) }?.let { prefs.edit().putString("mac_$h", it).apply(); o.put("canWake", true) }
            o.put("online", true).put("name", d.optString("name")).put("model", d.optString("modelName")).put("power", d.optString("PowerState", "on"))
                .put("os", d.optString("OS")).put("tokenAuth", d.optString("TokenAuthSupport"))
        }.onFailure { o.put("online", false) }
        return o
    }

    /** Wake-on-LAN (works when the TV allows "Power on with mobile" / network standby). */
    fun wake(): Boolean {
        val h = host() ?: return false
        val mac = prefs.getString("mac_$h", "").orEmpty()
        if (mac.isEmpty()) throw Exception("MAC address unknown: open this page once while the TV is on")
        val m = mac.split(':').map { it.toInt(16).toByte() }.toByteArray()
        val pkt = ByteArray(6) { 0xff.toByte() } + (1..16).flatMap { m.toList() }
        DatagramSocket().use { s ->
            s.broadcast = true
            val bc = h.substringBeforeLast('.') + ".255"
            for (a in listOf("255.255.255.255", bc)) for (p in listOf(9, 7)) runCatching { s.send(DatagramPacket(pkt, pkt.size, InetAddress.getByName(a), p)) }
        }
        return true
    }
}
