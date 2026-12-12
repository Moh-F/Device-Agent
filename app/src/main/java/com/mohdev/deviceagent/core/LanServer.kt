// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * LAN-only control API + browser panel. Reachable only from private IP ranges and only with the token
 * shown on the device screen (kept across restarts, can be renewed). Plain HTTP on the home network;
 * never expose it to the internet (no port forwarding).
 */
object LanServer {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "lan").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    /** Long-lived connections (live view, log stream): closed at once by "stop all sharing" (core/Share.kt). */
    private val longSocks: MutableSet<Socket> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Live viewers now: each entry tells its browser "session ended" and closes the connection. */
    private val liveEnders: MutableSet<() -> Unit> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun dropClients() {
        endLive()
        longSocks.forEach { runCatching { it.close() } }
        longSocks.clear()
    }

    /** Ends the current live view / remote control session: every viewer is told and disconnected (the page stops retrying). */
    fun endLive(): Int {
        val n = liveEnders.size
        liveEnders.toList().forEach { runCatching { it() } }
        return n
    }
    private var token = ""
    private var page = ""

    /** Shown on the agent screen while running. */
    var url by mutableStateOf("")
        private set
    /** Same page over Tailscale (works from anywhere) when Tailscale runs on this device. */
    var remoteUrl by mutableStateOf("")
        private set
    private var jmuxer = ByteArray(0)

    val running get() = server != null

    const val PORT = 8765
    /** Lets a central control page on another origin call the API. Safe because every call still needs the token. */
    private const val CORS = "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: X-Token, Content-Type\r\nAccess-Control-Allow-Methods: GET, POST, OPTIONS\r\nAccess-Control-Allow-Private-Network: true\r\n"
    private lateinit var app: Context

    private fun newToken(): String {
        val rnd = SecureRandom()
        return (1..24).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rnd.nextInt(36)] }.joinToString("")
    }

    /** Same token after a restart so bookmarks keep working; [rotate] makes the old one useless. */
    private fun loadToken(ctx: Context): String {
        val p = ctx.getSharedPreferences("agent", Context.MODE_PRIVATE)
        return p.getString("token", null)?.takeIf { it.length >= 20 } ?: newToken().also { p.edit().putString("token", it).apply() }
    }

    fun rotate(): String {
        if (!::app.isInitialized) return ""
        token = newToken()
        app.getSharedPreferences("agent", Context.MODE_PRIVATE).edit().putString("token", token).apply()
        refreshUrls()
        AppLog.i("lan", "token renewed")
        return token
    }

    fun running(): Boolean = server?.isClosed == false

    fun address(): String = server?.let { "http://${localIp() ?: "?"}:${it.localPort}" } ?: ""

    fun start(ctx: Context) {
        if (server != null) return
        app = ctx.applicationContext
        runCatching {
            token = loadToken(ctx)
            page = ctx.assets.open("panel.html").bufferedReader().use { it.readText() }
                .replace("{{APP_NAME}}", ctx.getString(com.mohdev.deviceagent.R.string.app_name).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", ""))
            val s = runCatching { ServerSocket(PORT) }.getOrElse { AppLog.w("lan", "port $PORT busy, using a random one"); ServerSocket(0) }
            server = s
            jmuxer = ctx.assets.open("jmuxer.min.js").use { it.readBytes() }
            refreshUrls()
            pool.execute { acceptLoop(s) }
            AppLog.i("lan", "started on port ${s.localPort}")
        }.onFailure { AppLog.e("lan", "start failed", it); stop() }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        url = ""; remoteUrl = ""
        AppLog.i("lan", "stopped")
    }

    private fun v4(): List<Inet4Address> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }.flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
    }.getOrDefault(emptyList())

    /** This device's private LAN IPv4 (used as target address by the relay). */
    fun lanIp(): String? = localIp()

    private fun localIp(): String? = v4().firstOrNull { it.isSiteLocalAddress }?.hostAddress
    fun tailscaleIp(): String? = v4().firstOrNull { Cmd.isTailscale(it.address) }?.hostAddress

    /** Re-reads the addresses (Wi-Fi change, Tailscale connected later). */
    fun refreshUrls() {
        val s = server ?: return
        url = "http://${localIp() ?: "?"}:${s.localPort}/?token=$token"
        remoteUrl = tailscaleIp()?.let { "http://$it:${s.localPort}/?token=$token" } ?: ""
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val c = runCatching { s.accept() }.getOrNull() ?: break
            pool.execute { runCatching { handle(c) }.onFailure { AppLog.d("lan", "conn: ${it.message}") }; runCatching { c.close() } }
        }
    }

    private fun readLine(i: BufferedInputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return if (b.size() == 0) null else b.toString("ISO-8859-1")
            if (c == '\n'.code) return b.toString("ISO-8859-1").trimEnd('\r')
            if (b.size() > 8192) throw IllegalStateException("line too long")
            b.write(c)
        }
    }

    private fun send(o: OutputStream, code: Int, type: String, body: ByteArray, extra: String = "") {
        val reason = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 402 -> "Payment Required"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Too Large"; 423 -> "Locked"; 429 -> "Too Many Requests"; 503 -> "Unavailable"; else -> "Error" }
        val head = "HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n$CORS$extra" + "Connection: close\r\n\r\n"
        o.write(head.toByteArray(Charsets.ISO_8859_1)); o.write(body); o.flush()
    }

    /** For the internet relay (Support), which calls this server on 127.0.0.1 on behalf of an allowed helper. */
    internal fun localToken(): String = token

    private fun tokenOk(given: String?): Boolean =
        given != null && MessageDigest.isEqual(given.toByteArray(), token.toByteArray())

    private fun handle(sock: Socket) {
        sock.soTimeout = 15_000
        val addr: InetAddress = sock.inetAddress
        val out = sock.getOutputStream()
        if (!Cmd.allowedClient(addr.address)) {
            send(out, 403, "text/plain", "Forbidden".toByteArray()); return
        }
        val input = BufferedInputStream(sock.getInputStream())
        val reqLine = readLine(input) ?: return
        val headers = HashMap<String, String>()
        while (true) {
            val l = readLine(input) ?: break
            if (l.isEmpty()) break
            val i = l.indexOf(':')
            if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
        }
        val parts = reqLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0]
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split("&").filter { it.contains("=") }
            .associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        if (method == "OPTIONS") { send(out, 200, "text/plain", ByteArray(0)); return }   // CORS preflight (central panel / hub)
        if (method == "GET" && path == "/jmuxer.js") { send(out, 200, "application/javascript; charset=utf-8", jmuxer); return }   // public library, no secret
        // "stop all sharing" on the device (core/Share.kt): nothing gets in until it is resumed there
        if (Share.isPaused()) {
            if (method == "GET" && path == "/") send(out, 423, "text/html; charset=utf-8", pausedPage().toByteArray())
            else send(out, 423, "application/json; charset=utf-8", "{\"error\":\"paused\"}".toByteArray())
            return
        }
        val ip = addr.hostAddress ?: "?"
        val tok = tokenOk(query["token"] ?: headers["x-token"])
        val cookie = SecRules.cookie(headers["cookie"], Security.COOKIE) ?: headers["x-session"]
        // remote helpers (core/Support.kt) call from this device itself with the token, their name and their level
        val helper = if (tok && addr.isLoopbackAddress) (headers["x-helper"] ?: query["helper"])
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault("?").take(40) } else null
        val level = SecRules.Level.of(headers["x-helper-level"] ?: query["level"])

        // password login of the browser page (core/Security.kt)
        if (method == "POST" && path == "/api/login") {
            if (helper != null) { send(out, 403, "text/plain", "Forbidden".toByteArray()); return }
            login(out, input, headers, ip, tok, cookie); return
        }
        if (method == "POST" && path == "/api/logout") {
            Security.logout(cookie)
            send(out, 200, "application/json; charset=utf-8", "{\"ok\":true}".toByteArray(), "Set-Cookie: ${Security.COOKIE}=; Max-Age=0; Path=/; HttpOnly; SameSite=Strict\r\n")
            return
        }
        val sess = Security.session(cookie)
        val auth: String = when {
            helper != null -> "helper"
            !Security.passSet -> if (tok) "token" else ""
            sess == SecRules.SessionState.OK -> "session"
            tok && SecRules.machinePath(method, path) -> "token"
            else -> ""
        }
        if (auth.isEmpty()) {
            if (Security.passSet && (tok || sess == SecRules.SessionState.PAIRED)) {
                // the link (or a known browser) leads to the login page; every other call says "log in"
                if (method == "GET" && path == "/") send(out, 401, "text/html; charset=utf-8", loginPage().toByteArray())
                else send(out, 401, "application/json; charset=utf-8", "{\"error\":\"login\"}".toByteArray())
            } else send(out, 403, "text/plain", "Forbidden".toByteArray())
            return
        }
        if (helper != null && !SecRules.helperAllows(level, method, path)) {
            send(out, 403, "application/json; charset=utf-8", JSONObject().put("error", "not allowed for helper level ${level.id}").toString().toByteArray()); return
        }
        if (method == "GET" && path == "/api/me") {
            send(out, 200, "application/json; charset=utf-8", Security.statusJson().put("auth", auth).put("helper", helper ?: "").put("level", if (helper != null) level.id else "owner").toString().toByteArray())
            return
        }
        // per-device licence (core/License.kt): the state can always be read; without a licence the page explains it
        // and every other call (API, live view, remote help through the relay) answers 402
        if (method == "GET" && path == "/api/license") { send(out, 200, "application/json; charset=utf-8", License.json().toString().toByteArray()); return }
        if (!License.allowed()) {
            if (method == "GET" && path == "/") send(out, 402, "text/html; charset=utf-8", licensePage().toByteArray())
            else send(out, 402, "application/json; charset=utf-8", License.json().put("error", "license").toString().toByteArray())
            return
        }
        val len = headers["content-length"]?.toLongOrNull() ?: 0L
        val raw = method == "POST" && path == DeviceApi.INSTALL_PATH
        if (len < 0 || (!raw && len > 262_144)) { send(out, 413, "text/plain", "Too large".toByteArray()); return }
        val body = if (raw) ByteArray(0) else ByteArray(len.toInt()).also { b ->
            var read = 0
            while (read < b.size) { val n = input.read(b, read, b.size - read); if (n < 0) break; read += n }
        }
        if (raw) sock.soTimeout = 300_000   // big APK over Wi-Fi
        // access log: page opens, live view, every change (not polling). Requests of the internet relay come from
        // this device itself and carry the helper's name.
        val who = helper?.let { "relay: $it" } ?: ip
        val where = if (helper != null) "internet relay, ${level.id}" else Access.where(addr.address)
        when {
            method == "GET" && path == "/" -> Access.add(who, "open page ($where)")
            method == "GET" && path == "/ws" -> Access.add(who, "live view")
            method == "POST" -> Access.add(who, path)
        }

        DeviceApi.handle(app, Req(method, path, query, headers, body, input, len))?.let { r ->
            send(out, r.code, r.type, r.body, r.extra); return
        }
        val json = "application/json; charset=utf-8"
        when {
            method == "GET" && path == "/" -> send(out, 200, "text/html; charset=utf-8", page.replace("{{TOKEN}}", token).toByteArray())
            method == "GET" && path == "/api/schema" -> send(out, 200, json, Settings.schemaJson().toByteArray())
            method == "GET" && path == "/api/settings" -> send(out, 200, json, Settings.toJson().toString().toByteArray())
            method == "POST" && path == "/api/settings" -> {
                val o = runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrNull()
                if (o == null) { send(out, 400, "text/plain", "Bad JSON".toByteArray()); return }
                var applied = 0
                val latch = java.util.concurrent.CountDownLatch(1)
                main.post { applied = Settings.applyJson(o); latch.countDown() }
                latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
                send(out, 200, json, JSONObject().put("applied", applied).toString().toByteArray())
            }
            method == "GET" && path == "/api/security" ->
                send(out, 200, json, Security.statusJson().put("sessions", Security.sessionsJson(cookie)).put("trusted", Support.trustedJson()).toString().toByteArray())
            method == "POST" && path == "/api/security" -> {
                val r = security(runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrDefault(JSONObject()), who, auth)
                send(out, r.first, json, r.second.toString().toByteArray())
            }
            method == "POST" && path == "/api/token" ->
                send(out, 200, json, JSONObject().put("token", rotate()).toString().toByteArray())
            method == "GET" && path == "/api/log" ->
                send(out, 200, json, org.json.JSONArray(AppLog.recent()).toString().toByteArray())
            method == "GET" && path == "/download" ->
                send(out, 200, "text/plain; charset=utf-8", AppLog.readAll().toByteArray(), "Content-Disposition: attachment; filename=\"app.log\"\r\n")
            method == "GET" && path == "/stream" -> stream(sock, out)
            method == "GET" && path == "/ws" && headers["upgrade"].equals("websocket", true) -> live(sock, input, out, headers["sec-websocket-key"] ?: return, who, helper == null || level != SecRules.Level.VIEW)
            else -> send(out, 404, "text/plain", "Not found".toByteArray())
        }
    }

    private fun readBody(input: BufferedInputStream, headers: Map<String, String>): String {
        val len = (headers["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 4096)
        val b = ByteArray(len)
        var read = 0
        while (read < len) { val n = input.read(b, read, len - read); if (n < 0) break; read += n }
        return String(b, 0, read, Charsets.UTF_8)
    }

    /** POST /api/login {"password"}: the link token or an expired session of this browser must come with it. */
    private fun login(out: OutputStream, input: BufferedInputStream, headers: Map<String, String>, ip: String, tok: Boolean, cookie: String?) {
        val pw = runCatching { JSONObject(readBody(input, headers)).optString("password") }.getOrDefault("")
        val paired = tok || Security.session(cookie) != SecRules.SessionState.GONE
        val r = Security.login(ip, pw, paired, cookie, headers["user-agent"] ?: "")
        val json = "application/json; charset=utf-8"
        val body = JSONObject().put("ok", r.code == 200)
        when (r.code) {
            200 -> {
                send(out, 200, json, body.put("session", r.cookie).toString().toByteArray(),
                    "Set-Cookie: ${Security.COOKIE}=${r.cookie}; Max-Age=${SecRules.MAX_MS / 1000}; Path=/; HttpOnly; SameSite=Strict\r\n")
                return
            }
            429 -> body.put("error", "wait").put("waitMs", r.waitMs)
            403 -> body.put("error", "link")
            400 -> body.put("error", "no password")
            else -> body.put("error", "wrong")
        }
        send(out, if (r.code == 429) 429 else r.code, json, body.toString().toByteArray())
    }

    /**
     * POST /api/security (owner only, never helpers):
     * password {current?, new} | clearPassword {current} | clearPin {current?} | logout {id} | logoutAll | untrust {hid}
     */
    private fun security(b: JSONObject, who: String, auth: String): Pair<Int, JSONObject> {
        val cur = b.optString("current")
        fun needPass() = Security.passSet && !Security.checkPassword(cur)
        return when (b.optString("action")) {
            "password" -> when (Security.setPassword(if (Security.passSet) cur else null, b.optString("new"), who)) {
                null -> 200 to JSONObject().put("ok", true)
                "current" -> 403 to JSONObject().put("error", "current")
                else -> 400 to JSONObject().put("error", "weak").put("min", SecRules.PASS_MIN)
            }
            "clearPassword" -> if (needPass()) 403 to JSONObject().put("error", "current") else { Security.clearPassword(who); 200 to JSONObject().put("ok", true) }
            "clearPin" -> if (needPass()) 403 to JSONObject().put("error", "current") else { Security.clearPin(who); 200 to JSONObject().put("ok", true) }
            "logout" -> 200 to JSONObject().put("ok", Security.logoutId(b.optString("id"), who))
            "logoutAll" -> { Security.logoutAll(who); 200 to JSONObject().put("ok", true) }
            "untrust" -> { Support.untrustHid(b.optString("hid"), who); 200 to JSONObject().put("ok", true) }
            else -> 400 to JSONObject().put("error", "action").put("auth", auth)
        }
    }

    /** Password page of the browser control page (the link token in the address, if any, is sent along). */
    private fun loginPage(): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;")
        val lang = Settings.lang()
        val dir = if (lang == "ar") "rtl" else "ltr"
        val name = esc(app.getString(com.mohdev.deviceagent.R.string.app_name))
        val t = SecText.loginTitle.get(lang); val pw = SecText.password.get(lang); val go = SecText.login.get(lang)
        val wrong = SecText.wrong.get(lang); val wait = SecText.wait.get(lang); val link = SecText.needLink.get(lang)
        return "<!doctype html><html lang=\"$lang\" dir=\"$dir\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>$name</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0B1220;color:#F1F5F9;font:17px system-ui,sans-serif}" +
            ".c{width:min(420px,92vw);padding:28px;border-radius:18px;background:#13264A;border:1px solid #22D3EE55}h1{font-size:22px;margin:0 0 6px}p{color:#94A3B8;margin:0 0 18px}" +
            "input{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #334155;background:#0B1220;color:#F1F5F9;font-size:18px}" +
            "button{margin-top:14px;width:100%;padding:12px;border:0;border-radius:10px;background:#22D3EE;color:#0B1220;font-size:17px;font-weight:600;cursor:pointer}" +
            "button:focus,input:focus{outline:3px solid #FFD60A;outline-offset:2px}#e{color:#F87171;min-height:22px;margin-top:10px}</style></head>" +
            "<body><form class=\"c\" id=\"f\"><h1>🔐 $name</h1><p>${esc(t)}</p><input id=\"p\" type=\"password\" autocomplete=\"current-password\" placeholder=\"${esc(pw)}\" autofocus>" +
            "<button>${esc(go)}</button><div id=\"e\"></div></form><script>" +
            "const T=new URLSearchParams(location.search).get('token')||'';const B=location.pathname.replace(/\\/[^/]*$/,'');" +
            "document.getElementById('f').onsubmit=async ev=>{ev.preventDefault();const e=document.getElementById('e');e.textContent='';" +
            "try{const r=await fetch(B+'/api/login'+(T?'?token='+encodeURIComponent(T):''),{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({password:document.getElementById('p').value})});" +
            "const j=await r.json();if(j.ok){location.replace(B+'/');return}" +
            "e.textContent=j.error==='wait'?'${esc(wait)}'.replace('%s',Math.ceil(j.waitMs/1000)):j.error==='link'?'${esc(link)}':'${esc(wrong)}'}catch(x){e.textContent=String(x)}};" +
            "</script></body></html>"
    }

    /** Shown instead of the control page while sharing is stopped on the device (core/Share.kt). */
    private fun pausedPage(): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val lang = Settings.lang()
        val dir = if (lang == "ar") "rtl" else "ltr"
        val t = esc(ShareText.paused.get(lang))
        return "<!doctype html><html lang=\"$lang\" dir=\"$dir\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>$t</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0B1220;color:#F1F5F9;font:17px system-ui,sans-serif}" +
            ".c{max-width:520px;margin:24px;padding:28px;border-radius:18px;background:#13264A;border:1px solid #F8717155}h1{font-size:22px;margin:0 0 12px}</style></head>" +
            "<body><div class=\"c\"><h1>⛔ $t</h1><p>${esc(ShareText.pageMsg.get(lang))}</p></div></body></html>"
    }

    /** Shown instead of the control page while this device has no licence (trial over, expired, blocked). */
    private fun licensePage(): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val lang = Settings.lang()
        val st = esc(LicText.state(lang))
        val dev = esc(License.pubId)
        val t = LicText.pageTitle.get(lang)
        val m = LicText.pageMsg.get(lang)
        val dir = if (lang == "ar") "rtl" else "ltr"
        return "<!doctype html><html lang=\"$lang\" dir=\"$dir\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>${esc(t)}</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0B1220;color:#F1F5F9;font:17px system-ui,sans-serif}" +
            ".c{max-width:520px;margin:24px;padding:28px;border-radius:18px;background:#13264A;border:1px solid #22D3EE55}h1{font-size:22px;margin:0 0 12px}b{color:#22D3EE}.n{direction:ltr;unicode-bidi:isolate;font-family:monospace;font-size:20px}</style></head>" +
            "<body><div class=\"c\"><h1>🔑 ${esc(t)}</h1><p><b>$st</b></p><p>${esc(LicText.device.get(lang))}: <span class=\"n\">$dev</span></p><p>${esc(m)}</p></div></body></html>"
    }

    private fun stream(sock: Socket, out: OutputStream) {
        sock.soTimeout = 0
        longSocks += sock
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\nConnection: keep-alive\r\n\r\n").toByteArray())
        val q = java.util.concurrent.LinkedBlockingQueue<String>()
        val l: (String) -> Unit = { q.offer(it) }
        AppLog.recent().forEach { q.offer(it) }
        AppLog.addListener(l)
        try {
            while (!sock.isClosed && server != null) {
                val line = q.poll(15, java.util.concurrent.TimeUnit.SECONDS)
                out.write((if (line != null) "data: $line\n\n" else ": keep-alive\n\n").toByteArray())
                out.flush()
            }
        } finally {
            AppLog.removeListener(l)
            longSocks -= sock
        }
    }

    /**
     * Live view + remote control over one WebSocket: binary frames out (H.264, see ScreenStream.frameMessage),
     * JSON text in ({"key":..}, {"tapN":..}, {"text":..}, {"quality":"low|medium|high"}), JSON status out.
     */
    private fun live(sock: Socket, input: BufferedInputStream, out: OutputStream, key: String, who: String, canInput: Boolean) {
        sock.soTimeout = 0
        sock.tcpNoDelay = true
        longSocks += sock
        out.write(Ws.handshake(key)); out.flush()
        val lock = Any()
        fun text(o: JSONObject) = synchronized(lock) { Ws.write(out, Ws.TEXT, o.toString().toByteArray()) }
        val viewer = ScreenStream.Viewer()
        val st = ScreenStream.join(viewer)
        AppLog.i("live", "viewer joined (${ScreenStream.viewerCount()})")
        val watch = Security.watchStart(who)
        var name = ""   // the browser's own name ("Moh · Chrome"), sent with "hello"; shown with the pointer on the device
        fun label() = name.ifEmpty { who }
        val ender: () -> Unit = { runCatching { text(JSONObject().put("type", "ended")) }; viewer.closed = true; runCatching { sock.close() } }
        liveEnders += ender
        fun status() = JSONObject().put("type", "status").put("screen", ScreenStream.state.name.lowercase())
            .put("w", ScreenStream.width).put("h", ScreenStream.height).put("realW", ScreenStream.realW).put("realH", ScreenStream.realH)
            .put("control", Control.serviceOn).put("adb", DeviceShell.state.name.lowercase()).put("error", ScreenStream.lastError)
            .put("quality", Settings.str("streamQuality")).put("ptrDevice", Pointer.available())
        text(status().put("screen", st.name.lowercase()))
        val writer = pool.submit(Runnable {
            var lastStatus = 0L
            try {
                while (!viewer.closed && !sock.isClosed) {
                    val f = viewer.queue.poll(1, java.util.concurrent.TimeUnit.SECONDS)
                    if (f != null) synchronized(lock) { Ws.write(out, Ws.BINARY, f) }
                    if (System.currentTimeMillis() - lastStatus > 2000) { lastStatus = System.currentTimeMillis(); text(status()) }
                }
            } catch (_: Exception) { viewer.closed = true }
        })
        try {
            while (!viewer.closed) {
                val fr = Ws.read(input, 65_536) ?: break
                when (fr.opcode) {
                    Ws.CLOSE -> break
                    Ws.PING -> synchronized(lock) { Ws.write(out, Ws.PONG, fr.payload) }
                    Ws.TEXT -> {
                        val o = runCatching { JSONObject(String(fr.payload, Charsets.UTF_8)) }.getOrNull() ?: continue
                        when {
                            o.has("quality") -> { val q = o.optString("quality"); main.post { Settings.set("streamQuality", q); ScreenStream.restart() } }
                            o.optString("type") == "keyframe" -> ScreenStream.requestKeyFrame()
                            o.optString("type") == "consent" -> ScreenStream.requestConsent()
                            o.optString("type") == "hello" -> {
                                name = Pointer.cleanName(o.optString("name"))
                                if (name.isNotEmpty()) Security.watchRename(watch, if (who.startsWith("relay")) "$name (relay)" else name)
                                text(JSONObject().put("type", "hello").put("canInput", canInput).put("ptrDevice", Pointer.available()).put("color", String.format("#%06X", Pointer.colorFor(label()) and 0xFFFFFF)))
                            }
                            // pointer position: also for view-only helpers ("look here"), it changes nothing on the device
                            o.optString("type") == "ptr" -> if (o.optBoolean("hide")) Pointer.hide(watch)
                                else Pointer.move(watch, label(), o.optDouble("x"), o.optDouble("y"), o.optBoolean("down"))
                            // drawing on the device screen to guide the person: also for view-only helpers, changes nothing
                            o.optString("type") == "draw" -> o.optJSONArray("pts")?.let { Annotate.draw(watch, it, o.optString("c"), o.optBoolean("start")) }
                            o.optString("type") == "drawClear" -> Annotate.clear(if (o.optBoolean("all")) null else watch)
                            !canInput -> text(JSONObject().put("type", "input").put("ok", false).put("error", "view only"))
                            else -> {
                                o.optJSONArray("tapN")?.takeIf { it.length() == 2 }?.let { Pointer.click(watch, label(), it.optDouble(0), it.optDouble(1)) }
                                o.optJSONArray("swipeN")?.takeIf { it.length() == 5 }?.let { Pointer.click(watch, label(), it.optDouble(2), it.optDouble(3)) }
                                val r = Control.input(o)
                                text(JSONObject().put("type", "input").put("ok", r.ok).put("via", r.via).put("error", r.msg))
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            ScreenStream.leave(viewer)
            Security.watchEnd(watch)
            Pointer.hide(watch)
            longSocks -= sock
            liveEnders -= ender
            writer.cancel(true)
            AppLog.i("live", "viewer left (${ScreenStream.viewerCount()})")
        }
    }
}
