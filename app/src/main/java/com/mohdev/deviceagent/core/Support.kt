// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Remote help over the internet (relay/ on Cloudflare): works for ANY device, at home or far away, without
 * Tailscale or open ports. The device connects OUT to the relay and shows a 9-digit support code. A helper enters
 * the code on the relay page; this device asks its owner (once / always for this person / no). Only then the
 * helper gets a private link, and the relay forwards that link's requests and live view here, where they are
 * replayed against the agent's own control server on 127.0.0.1. The LAN token never leaves the device.
 *
 * "Always available" (setting supportAlways) keeps the same code across restarts, so a trusted helper can come back
 * any time; otherwise the session ends when the owner presses stop.
 */
object Support {
    enum class State { OFF, CONNECTING, ONLINE, ERROR }
    enum class Answer { ONCE, ALWAYS, DENY }
    class Request(val id: Long, val hid: String, val name: String, val from: String, val at: Long = System.currentTimeMillis())
    class Helper(val sid: String, val hid: String, val name: String, val level: SecRules.Level = SecRules.Level.CONTROL)

    var state by mutableStateOf(State.OFF); private set
    var code by mutableStateOf(""); private set
    var error by mutableStateOf(""); private set
    /** Helpers waiting for the owner's answer (shown as a dialog). */
    val pending = mutableStateListOf<Request>()
    /** Helpers who were let in (their private link works until revoked or the session ends). */
    val helpers = mutableStateListOf<Helper>()

    private const val TAG = "support"
    private const val ASK_TIMEOUT_MS = 120_000L
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "support").apply { isDaemon = true } }
    @Volatile private var wanted = false
    @Volatile private var conn: Conn? = null
    private var key = ""
    private var thread: Thread? = null

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val p = prefs()
        if (Settings.bool("supportAlways")) {
            code = p.getString("code", "") ?: ""
            key = p.getString("key", "") ?: ""
            runCatching {
                val a = JSONArray(p.getString("helpers", "[]"))
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    // 0.8.x saved no level: those helpers had full access then
                    helpers.add(Helper(it.getString("sid"), it.optString("hid"), it.optString("name"), SecRules.Level.of(it.optString("level", "apps"))))
                }
            }
        }
    }

    private fun prefs() = app.getSharedPreferences("support", Context.MODE_PRIVATE)

    fun base(): String = Settings.str("relayUrl").trim().trimEnd('/')

    /** The page a helper opens (the code is filled in). */
    fun helpUrl(): String = if (code.isEmpty()) "" else "${base()}/?code=$code"

    fun host(): String = runCatching { URL(base()).host }.getOrDefault(base())

    /** Called every 30 s by the watchdog and when the service starts: keeps "always available" online. */
    fun sync() {
        if (Settings.bool("supportAlways") && !wanted && !Share.isPaused()) start()
    }

    @Synchronized
    fun start() {
        if (wanted || Share.isPaused()) return
        wanted = true
        error = ""
        state = State.CONNECTING
        thread = Thread({ loop() }, "support-link").apply { isDaemon = true; start() }
    }

    /** Stops helping. [end] = also close the session on the relay (the code and every helper link stop working). */
    fun stop(end: Boolean = true) {
        wanted = false
        val c = conn
        pool.execute {
            if (end) runCatching { c?.send(JSONObject().put("t", "end")) }
            c?.close()
        }
        if (end) {
            code = ""; key = ""
            helpers.clear(); pending.clear()
            prefs().edit().remove("code").remove("key").remove("helpers").apply()
        }
        state = State.OFF
    }

    /** Level the owner chose per request id, used when the relay confirms the link ("granted"). */
    private val grantLevel = ConcurrentHashMap<Long, SecRules.Level>()

    fun answer(r: Request, a: Answer, level: SecRules.Level = SecRules.Level.of(Settings.str("helperLevel"))) {
        pending.removeAll { it.id == r.id }
        if (a != Answer.DENY) {
            grantLevel[r.id] = level
            Access.sec("relay: ${r.name}", if (a == Answer.ALWAYS) "helper always allowed (${level.id}, ${Settings.int("trustDays")} d)" else "helper allowed once (${level.id})")
        } else Access.sec("relay: ${r.name}", "helper declined")
        val c = conn ?: return
        pool.execute {
            if (a == Answer.DENY) {
                c.send(JSONObject().put("t", "deny").put("id", r.id))
                AppLog.i(TAG, "helper refused")
                return@execute
            }
            if (a == Answer.ALWAYS && r.hid.isNotEmpty()) trust(r.hid, r.name, level)
            c.send(JSONObject().put("t", "allow").put("id", r.id))
        }
    }

    fun revoke(h: Helper) {
        helpers.removeAll { it.sid == h.sid }
        saveHelpers()
        untrust(h.hid)
        Access.sec("relay: ${h.name}", "helper removed")
        pool.execute { conn?.send(JSONObject().put("t", "revoke").put("sid", h.sid)) }
    }

    /** People with "always allow" that did not run out yet (expired ones are dropped here). */
    fun trustedList(): List<SecRules.Trusted> {
        if (!::app.isInitialized) return emptyList()
        val now = System.currentTimeMillis()
        val raw = prefs().getStringSet("trusted", emptySet())!!
        val all = raw.mapNotNull { SecRules.parseTrusted(it, now, Settings.int("trustDays")) }
        val live = all.filter { it.until > now }
        val enc = live.map { it.encode() }.toSet()
        if (enc != raw) prefs().edit().putStringSet("trusted", enc).apply()   // drops expired, dates old 0.8.x entries
        return live
    }

    fun trustedCount(): Int = trustedList().size

    fun trustedJson(): JSONArray = JSONArray().also { a ->
        trustedList().forEach { a.put(JSONObject().put("hid", it.hid.take(8)).put("name", it.name).put("level", it.level.id).put("until", it.until)) }
    }

    fun forgetTrusted(by: String = "device") {
        prefs().edit().remove("trusted").apply()
        Access.sec(by, "all trusted helpers forgotten")
    }

    /** Removes a trusted person by the short id the panel shows, and ends their link. */
    fun untrustHid(short: String, by: String) {
        if (short.length < 8) return
        trustedList().filter { it.hid.startsWith(short) }.forEach { t ->
            untrust(t.hid)
            helpers.filter { it.hid == t.hid }.forEach { h -> main.post { revoke(h) } }
            Access.sec(by, "trusted helper removed: ${t.name}")
        }
    }

    private fun trustedEntry(hid: String): SecRules.Trusted? = if (hid.isEmpty()) null else trustedList().firstOrNull { it.hid == hid }

    private fun trust(hid: String, name: String, level: SecRules.Level) {
        val s = prefs().getStringSet("trusted", emptySet())!!.filterNot { it.substringBefore('\t') == hid }.toMutableSet()
        s.add(SecRules.Trusted(hid, name.replace('\t', ' '), level, System.currentTimeMillis() + Settings.int("trustDays") * 86_400_000L).encode())
        prefs().edit().putStringSet("trusted", s).apply()
    }

    private fun untrust(hid: String) {
        val s = prefs().getStringSet("trusted", emptySet())!!.filterNot { it.substringBefore('\t') == hid }.toSet()
        prefs().edit().putStringSet("trusted", s).apply()
    }

    private fun saveHelpers() {
        if (!Settings.bool("supportAlways")) return
        val a = JSONArray()
        helpers.forEach { a.put(JSONObject().put("sid", it.sid).put("hid", it.hid).put("name", it.name).put("level", it.level.id)) }
        prefs().edit().putString("helpers", a.toString()).apply()
    }

    private fun ui(f: () -> Unit) = main.post(f)

    // ------------------------------------------------------------------------------------------------ connection

    private fun loop() {
        var backoff = 2_000L
        while (wanted) {
            try {
                if (code.isEmpty() || key.isEmpty()) newSession()
                val c = Conn.open(base(), "/v1/agent/$code?key=$key" + if (Settings.bool("supportAlways")) "&persist=1" else "")
                conn = c
                ui { state = State.ONLINE; error = "" }
                AppLog.i(TAG, "online at ${host()}")
                backoff = 2_000L
                c.run(::onText, ::onBinary)
            } catch (e: Exception) {
                if (!wanted) break
                val msg = e.message ?: e.javaClass.simpleName
                if (msg.contains(" 404") || msg.contains(" 403")) {   // session expired on the relay: new code
                    AppLog.i(TAG, "session gone, asking for a new code")
                    ui { code = ""; helpers.clear() }
                    code = ""; key = ""
                    prefs().edit().remove("code").remove("key").remove("helpers").apply()
                } else {
                    AppLog.w(TAG, "relay link: $msg")
                    ui { state = State.ERROR; error = msg.take(120) }
                }
            } finally {
                conn?.close(); conn = null
                closeChannels()
            }
            if (!wanted) break
            Thread.sleep(backoff)
            backoff = minOf(backoff * 2, 60_000L)
            ui { if (wanted) state = State.CONNECTING }
        }
        ui { state = State.OFF }
    }

    private fun newSession() {
        val c = URL("${base()}/v1/session").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = 15_000; c.readTimeout = 15_000
            c.doOutput = true; c.outputStream.use { it.write(ByteArray(0)) }
            if (c.responseCode != 200) throw java.io.IOException("relay answered ${c.responseCode}")
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            val newCode = o.getString("code"); key = o.getString("key")
            code = newCode
            ui { code = newCode; helpers.clear() }
            if (Settings.bool("supportAlways")) prefs().edit().putString("code", newCode).putString("key", key).remove("helpers").apply()
            AppLog.i(TAG, "new support code")
        } finally { c.disconnect() }
    }

    private fun onText(s: String) {
        val m = runCatching { JSONObject(s) }.getOrNull() ?: return
        when (m.optString("t")) {
            "join" -> {
                val r = Request(m.optLong("id"), m.optString("hid"), m.optString("name").ifBlank { "?" }, m.optString("from"))
                val t = trustedEntry(r.hid)
                if (t != null) {
                    AppLog.i(TAG, "trusted helper let in")
                    grantLevel[r.id] = t.level
                    Access.sec("relay: ${r.name}", "trusted helper let in (${t.level.id})")
                    conn?.send(JSONObject().put("t", "allow").put("id", r.id))
                } else ask(r)
            }
            "left" -> { val id = m.optLong("id"); ui { pending.removeAll { it.id == id } } }
            "granted" -> {
                val lv = grantLevel.remove(m.optLong("id")) ?: trustedEntry(m.optString("hid"))?.level ?: SecRules.Level.VIEW
                val h = Helper(m.optString("sid"), m.optString("hid"), m.optString("name").ifBlank { "?" }, lv)
                ui { helpers.removeAll { it.hid.isNotEmpty() && it.hid == h.hid }; helpers.add(h); saveHelpers() }
                Access.add("relay: ${h.name}", "remote help allowed")
                Notice.show(Tri("${h.name} متصل الآن للمساعدة", "${h.name} is now connected to help", "${h.name} ist jetzt zur Hilfe verbunden").get(Settings.lang()), 8)
            }
            "http" -> http(m)
            "reqend" -> (chans[m.optInt("ch")] as? HttpChan)?.body?.offer(END)
            "cancel" -> chans.remove(m.optInt("ch"))?.close()
            "wsopen" -> wsOpen(m)
            "wtext" -> (chans[m.optInt("ch")] as? WsChan)?.write(Ws.TEXT, m.optString("d").toByteArray())
            "wclose" -> chans.remove(m.optInt("ch"))?.close()
        }
    }

    private fun onBinary(b: ByteArray) {
        if (b.size < 4) return
        val ch = ((b[0].toInt() and 0xff) shl 24) or ((b[1].toInt() and 0xff) shl 16) or ((b[2].toInt() and 0xff) shl 8) or (b[3].toInt() and 0xff)
        when (val c = chans[ch]) {
            is HttpChan -> c.body.offer(b.copyOfRange(4, b.size))
            is WsChan -> c.write(Ws.BINARY, b.copyOfRange(4, b.size))
            null -> {}
        }
    }

    /** Shows the question on this device: bring the agent to the front (its dialog asks) and a message as fallback. */
    private fun ask(r: Request) {
        ui {
            pending.removeAll { it.hid.isNotEmpty() && it.hid == r.hid }
            pending.add(r)
        }
        runCatching {
            app.startActivity(Intent().setClassName(app, "${app.packageName}.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
        Notice.show(Tri("${r.name} يريد مساعدتك عن بعد. افتح «وكيل الأجهزة» للموافقة.", "${r.name} wants to help you remotely. Open Device Agent to answer.",
            "${r.name} möchte dir aus der Ferne helfen. Device Agent öffnen, um zu antworten.").get(Settings.lang()), 20)
        main.postDelayed({ if (pending.any { it.id == r.id }) answer(r, Answer.DENY) }, ASK_TIMEOUT_MS)
    }

    // ------------------------------------------------------------------------------------------------ tunnel

    private val END = ByteArray(0)
    private val chans = ConcurrentHashMap<Int, Chan>()
    /** Paths a helper may not use through the relay. */
    private val blocked = setOf("/api/token")

    private interface Chan { fun close() }

    private class HttpChan : Chan {
        val body = LinkedBlockingQueue<ByteArray>()
        @Volatile var conn: HttpURLConnection? = null
        @Volatile var closed = false
        override fun close() { closed = true; body.offer(ByteArray(0)); runCatching { conn?.disconnect() } }
    }

    private class WsChan(val sock: Socket) : Chan {
        private val out = sock.getOutputStream()
        fun write(op: Int, b: ByteArray) { runCatching { synchronized(this) { Ws.writeMasked(out, op, b) } }.onFailure { close() } }
        override fun close() { runCatching { sock.close() } }
    }

    private fun closeChannels() { chans.values.forEach { it.close() }; chans.clear() }

    private fun nameOf(sid: String): String = helpers.firstOrNull { it.sid == sid }?.name ?: "?"
    /** Unknown link (e.g. after a restart without "always available") = view only. */
    private fun levelOf(sid: String): SecRules.Level = helpers.firstOrNull { it.sid == sid }?.level ?: SecRules.Level.VIEW

    private fun http(m: JSONObject) {
        val ch = m.optInt("ch")
        val c = HttpChan()
        chans[ch] = c
        val link = conn ?: return
        pool.execute {
            try {
                val p = m.optString("p", "/").let { if (it.startsWith("/")) it else "/$it" }
                val method = m.optString("m", "GET")
                if (p.substringBefore('?') in blocked) {
                    link.send(JSONObject().put("t", "head").put("ch", ch).put("s", 403).put("ct", "text/plain"))
                    link.sendBin(ch, "Not available through remote help".toByteArray())
                    return@execute
                }
                val u = URL("http://127.0.0.1:${LanServer.PORT}$p")
                val hc = u.openConnection() as HttpURLConnection
                c.conn = hc
                hc.requestMethod = method
                hc.instanceFollowRedirects = false
                hc.connectTimeout = 5_000
                hc.readTimeout = 0
                hc.setRequestProperty("X-Token", LanServer.localToken())
                hc.setRequestProperty("X-Helper", java.net.URLEncoder.encode(nameOf(m.optString("sid")), "UTF-8"))
                hc.setRequestProperty("X-Helper-Level", levelOf(m.optString("sid")).id)
                m.optString("ct").takeIf { it.isNotEmpty() }?.let { hc.setRequestProperty("Content-Type", it) }
                if (method == "POST" || method == "PUT") {
                    hc.doOutput = true
                    val len = m.optLong("len")
                    if (len > 0) {
                        hc.setFixedLengthStreamingMode(len)
                        hc.outputStream.use { o -> pipeBody(c, o) }
                    } else {
                        val buf = ByteArrayOutputStream()
                        pipeBody(c, buf)
                        hc.setFixedLengthStreamingMode(buf.size())
                        hc.outputStream.use { it.write(buf.toByteArray()) }
                    }
                }
                val code = hc.responseCode
                val head = JSONObject().put("t", "head").put("ch", ch).put("s", code).put("ct", hc.contentType ?: "application/octet-stream")
                hc.getHeaderField("Content-Disposition")?.let { head.put("cd", it) }
                link.send(head)
                val input: InputStream? = if (code >= 400) hc.errorStream else hc.inputStream
                input?.use { i ->
                    val buf = ByteArray(64 * 1024)
                    while (!c.closed) {
                        val n = i.read(buf); if (n < 0) break
                        link.sendBin(ch, buf.copyOf(n))
                    }
                }
            } catch (e: Exception) {
                if (!c.closed) runCatching {
                    link.send(JSONObject().put("t", "head").put("ch", ch).put("s", 502).put("ct", "text/plain"))
                    link.sendBin(ch, (e.message ?: "error").toByteArray())
                }
            } finally {
                runCatching { link.send(JSONObject().put("t", "fin").put("ch", ch)) }
                chans.remove(ch)
                runCatching { c.conn?.disconnect() }
            }
        }
    }

    private fun pipeBody(c: HttpChan, o: OutputStream) {
        while (true) {
            val b = c.body.poll(60, TimeUnit.SECONDS) ?: throw java.io.IOException("upload stalled")
            if (b.isEmpty()) break
            o.write(b)
        }
    }

    private fun wsOpen(m: JSONObject) {
        val ch = m.optInt("ch")
        val link = conn ?: return
        pool.execute {
            var sock: Socket? = null
            try {
                val p = m.optString("p", "/ws")
                sock = Socket("127.0.0.1", LanServer.PORT)
                sock.tcpNoDelay = true
                val input = java.io.BufferedInputStream(sock.getInputStream())
                Ws.clientHandshake(sock.getOutputStream(), input, "127.0.0.1:${LanServer.PORT}",
                    p + (if (p.contains('?')) "&" else "?") + "token=" + LanServer.localToken() +
                        "&helper=" + java.net.URLEncoder.encode(nameOf(m.optString("sid")), "UTF-8") + "&level=" + levelOf(m.optString("sid")).id)
                val c = WsChan(sock)
                chans[ch] = c
                while (true) {
                    val f = Ws.read(input, 8 shl 20) ?: break
                    when (f.opcode) {
                        Ws.TEXT -> link.send(JSONObject().put("t", "wtext").put("ch", ch).put("d", String(f.payload, Charsets.UTF_8)))
                        Ws.BINARY -> if (f.payload.size <= (1 shl 20) - 64) link.sendBin(ch, f.payload)   // the relay's frame limit
                        Ws.PING -> c.write(Ws.PONG, f.payload)
                        Ws.CLOSE -> break
                    }
                }
            } catch (_: Exception) {
            } finally {
                runCatching { sock?.close() }
                if (chans.remove(ch) != null || sock == null) runCatching { link.send(JSONObject().put("t", "wclose").put("ch", ch)) }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ relay socket

    /** The device's own WebSocket to the relay (TLS, client side, masked frames). */
    private class Conn(private val sock: Socket, private val input: java.io.BufferedInputStream) {
        private val out = sock.getOutputStream()
        @Volatile private var closed = false

        fun send(o: JSONObject) = write(Ws.TEXT, o.toString().toByteArray())

        fun sendBin(ch: Int, body: ByteArray) {
            val b = ByteArray(body.size + 4)
            b[0] = (ch ushr 24).toByte(); b[1] = (ch ushr 16).toByte(); b[2] = (ch ushr 8).toByte(); b[3] = ch.toByte()
            System.arraycopy(body, 0, b, 4, body.size)
            write(Ws.BINARY, b)
        }

        private fun write(op: Int, b: ByteArray) { synchronized(this) { Ws.writeMasked(out, op, b) } }

        fun run(onText: (String) -> Unit, onBinary: (ByteArray) -> Unit) {
            val ping = Thread({
                while (!closed) {
                    try { Thread.sleep(25_000) } catch (_: InterruptedException) { break }
                    runCatching { write(Ws.TEXT, """{"t":"ping"}""".toByteArray()) }.onFailure { close() }
                }
            }, "support-ping").apply { isDaemon = true; start() }
            try {
                while (!closed) {
                    val f = Ws.read(input, 4 shl 20) ?: break
                    when (f.opcode) {
                        Ws.TEXT -> { val s = String(f.payload, Charsets.UTF_8); if (s != """{"t":"pong"}""") onText(s) }
                        Ws.BINARY -> onBinary(f.payload)
                        Ws.PING -> write(Ws.PONG, f.payload)
                        Ws.CLOSE -> break
                    }
                }
            } finally { ping.interrupt(); close() }
        }

        fun close() { closed = true; runCatching { sock.close() } }

        companion object {
            fun open(base: String, path: String): Conn {
                val u = URL(base)
                val tls = u.protocol == "https"
                val port = if (u.port > 0) u.port else if (tls) 443 else 80
                val s: Socket = if (tls) {
                    (SSLSocketFactory.getDefault().createSocket(u.host, port) as SSLSocket).also { ss ->
                        ss.soTimeout = 20_000
                        ss.startHandshake()
                        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(u.host, ss.session)) {
                            ss.close(); throw java.io.IOException("certificate does not match ${u.host}")
                        }
                    }
                } else Socket(u.host, port)
                s.soTimeout = 20_000
                val input = java.io.BufferedInputStream(s.getInputStream())
                Ws.clientHandshake(s.getOutputStream(), input, if (u.port > 0) "${u.host}:${u.port}" else u.host, path)
                s.soTimeout = 70_000   // pong every 25 s keeps reads flowing; silence = dead link
                s.tcpNoDelay = true
                return Conn(s, input)   // same buffered stream: it may already hold the first frames
            }
        }
    }
}
