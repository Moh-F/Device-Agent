// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Protection of the agent (rules in [SecRules]):
 * - PIN of the app on the device (TV remote / touch; fingerprint or face on phones in front of it). Asked before the
 *   settings, the control link, "always available" help and "always allow this person". Stays open [lockMinutes].
 * - Password of the browser control page. Once set, the link token alone no longer opens the page: the browser logs in
 *   and gets a session cookie. Remote helpers (internet relay) keep their own consent and level instead.
 * - "Screen shared" badge while anyone watches the live view.
 * Secrets are stored only as PBKDF2 hashes, sessions only as SHA-256 of the cookie.
 */
object Security {
    private lateinit var prefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())

    var pinSet by mutableStateOf(false); private set
    var passSet by mutableStateOf(false); private set
    /** True while the app is open after the PIN (or fingerprint). */
    var unlocked by mutableStateOf(false); private set

    const val COOKIE = "das"

    fun init(ctx: Context) {
        prefs = ctx.applicationContext.getSharedPreferences("security", Context.MODE_PRIVATE)
        pinSet = prefs.getString("pin", null) != null
        passSet = prefs.getString("pass", null) != null
        loadSessions()
    }

    private fun ready() = ::prefs.isInitialized

    // ------------------------------------------------------------------------------------------ app PIN

    /** The app needs the PIN before a protected step. */
    fun locked(): Boolean = pinSet && !unlocked

    private val relockTask = Runnable { unlocked = false }

    fun unlock() {
        unlocked = true
        main.removeCallbacks(relockTask)
        main.postDelayed(relockTask, Settings.int("lockMinutes").coerceAtLeast(1) * 60_000L)
    }

    fun relock() { main.removeCallbacks(relockTask); unlocked = false }

    /** Milliseconds until the next PIN try is allowed (0 = now). */
    fun pinWaitMs(): Long = (prefs.getLong("pinUntil", 0) - System.currentTimeMillis()).coerceAtLeast(0)

    sealed class PinResult { object Ok : PinResult(); class Wrong(val left: Int) : PinResult(); class Wait(val ms: Long) : PinResult() }

    fun checkPin(pin: String): PinResult {
        pinWaitMs().takeIf { it > 0 }?.let { return PinResult.Wait(it) }
        if (SecRules.verify(pin, prefs.getString("pin", null))) {
            prefs.edit().putInt("pinFails", 0).putLong("pinUntil", 0).apply()
            unlock()
            return PinResult.Ok
        }
        val f = prefs.getInt("pinFails", 0) + 1
        val wait = SecRules.lockMs(f)
        prefs.edit().putInt("pinFails", f).putLong("pinUntil", if (wait > 0) System.currentTimeMillis() + wait else 0).apply()
        Access.sec("device", if (wait > 0) "wrong PIN ($f), locked ${wait / 1000}s" else "wrong PIN ($f)")
        return if (wait > 0) PinResult.Wait(wait) else PinResult.Wrong(5 - f)
    }

    /** Biometric success on a phone counts like the right PIN. */
    fun biometricOk() {
        prefs.edit().putInt("pinFails", 0).putLong("pinUntil", 0).apply()
        unlock()
    }

    fun setPin(pin: String): Boolean {
        if (!SecRules.pinValid(pin)) return false
        prefs.edit().putString("pin", SecRules.hash(pin, SecRules.ITER_PIN)).putInt("pinFails", 0).apply()
        pinSet = true
        unlock()
        Access.sec("device", "app PIN set")
        return true
    }

    fun clearPin(by: String) {
        prefs.edit().remove("pin").remove("pinFails").remove("pinUntil").apply()
        main.post { pinSet = false; unlocked = false }
        Access.sec(by, "app PIN removed")
    }

    // ------------------------------------------------------------------------------------------ panel password

    fun checkPassword(p: String): Boolean = SecRules.verify(p, prefs.getString("pass", null))

    /** Returns null on success, else an error id: "current" (wrong current password) or "weak". */
    fun setPassword(current: String?, new: String, by: String): String? {
        if (passSet && !checkPassword(current ?: "")) { Access.sec(by, "password change refused (wrong current)"); return "current" }
        if (!SecRules.passValid(new)) return "weak"
        prefs.edit().putString("pass", SecRules.hash(new, SecRules.ITER_PASS)).apply()
        main.post { passSet = true }
        passSet = true
        Access.sec(by, if (current == null) "panel password set" else "panel password changed")
        return null
    }

    /** From the device (after the PIN) or from the panel with the current password. Signs out every browser. */
    fun clearPassword(by: String) {
        prefs.edit().remove("pass").apply()
        passSet = false
        main.post { passSet = false }
        logoutAll(by, log = false)
        Access.sec(by, "panel password removed")
    }

    // ------------------------------------------------------------------------------------------ sessions

    private class Sess(val created: Long, @Volatile var seen: Long, var authAt: Long, val ip: String, val ua: String)
    private val sessions = ConcurrentHashMap<String, Sess>()   // key = SHA-256 of the cookie value
    private var savedAt = 0L

    private fun loadSessions() {
        runCatching {
            val o = JSONObject(prefs.getString("sessions", "{}") ?: "{}")
            for (k in o.keys()) o.getJSONObject(k).let { sessions[k] = Sess(it.getLong("c"), it.getLong("s"), it.getLong("a"), it.optString("ip"), it.optString("ua")) }
        }
    }

    private fun saveSessions() {
        val now = System.currentTimeMillis()
        sessions.entries.removeAll { SecRules.sessionState(now, it.value.created, it.value.seen, it.value.authAt) == SecRules.SessionState.GONE }
        val o = JSONObject()
        sessions.forEach { (k, s) -> o.put(k, JSONObject().put("c", s.created).put("s", s.seen).put("a", s.authAt).put("ip", s.ip).put("ua", s.ua)) }
        prefs.edit().putString("sessions", o.toString()).apply()
        savedAt = now
    }

    /** State of the browser that sent [cookie] (also marks it as used). */
    fun session(cookie: String?): SecRules.SessionState {
        if (cookie.isNullOrEmpty() || !ready()) return SecRules.SessionState.GONE
        val s = sessions[SecRules.sha256(cookie)] ?: return SecRules.SessionState.GONE
        val now = System.currentTimeMillis()
        val st = SecRules.sessionState(now, s.created, s.seen, s.authAt)
        if (st == SecRules.SessionState.OK) {
            s.seen = now
            if (now - savedAt > 600_000) synchronized(this) { saveSessions() }
        }
        return st
    }

    private val loginFails = ConcurrentHashMap<String, Pair<Int, Long>>()   // ip -> fails, locked until

    class Login(val code: Int, val cookie: String? = null, val waitMs: Long = 0)

    /**
     * Password login of a browser. [paired] = it came with the link token or is a browser this device knows
     * (expired session); a stranger on the network without the link cannot even try.
     */
    @Synchronized
    fun login(ip: String, password: String, paired: Boolean, oldCookie: String?, ua: String): Login {
        if (!passSet) return Login(400)
        if (!paired) return Login(403)
        val now = System.currentTimeMillis()
        val (f0, until) = loginFails[ip] ?: (0 to 0L)
        if (until > now) return Login(429, waitMs = until - now)
        if (!checkPassword(password)) {
            val f = f0 + 1
            val wait = SecRules.lockMs(f)
            loginFails[ip] = f to (if (wait > 0) now + wait else 0L)
            Access.sec(ip, if (wait > 0) "wrong panel password ($f), locked ${wait / 1000}s" else "wrong panel password ($f)")
            if (f == 5 && Settings.bool("loginNotify")) notice(Tri("⚠ محاولات دخول خاطئة للوحة التحكم من %s", "⚠ Wrong control-page passwords from %s", "⚠ Falsche Passwörter für die Steuerseite von %s"), ip)
            return if (wait > 0) Login(429, waitMs = wait) else Login(401)
        }
        loginFails.remove(ip)
        oldCookie?.let { sessions.remove(SecRules.sha256(it)) }
        val cookie = SecRules.hex(SecRules.random(24))
        sessions[SecRules.sha256(cookie)] = Sess(now, now, now, ip, ua.take(120))
        saveSessions()
        Access.sec(ip, "logged in to the control page")
        if (Settings.bool("loginNotify")) notice(Tri("🔐 دخول جديد إلى لوحة التحكم من %s", "🔐 New login to the control page from %s", "🔐 Neue Anmeldung an der Steuerseite von %s"), ip)
        return Login(200, cookie)
    }

    private fun notice(t: Tri, ip: String) { runCatching { Notice.show(t.get(Settings.lang()).format(ip), 8) } }

    @Synchronized
    fun logout(cookie: String?) {
        if (cookie != null && sessions.remove(SecRules.sha256(cookie)) != null) saveSessions()
    }

    @Synchronized
    fun logoutAll(by: String, log: Boolean = true) {
        sessions.clear()
        if (ready()) saveSessions()
        if (log) Access.sec(by, "all browsers signed out")
    }

    /** Ends one session by the short id the panel shows (first 8 characters of the stored hash). */
    @Synchronized
    fun logoutId(id: String, by: String): Boolean {
        val k = sessions.keys.firstOrNull { it.startsWith(id) && id.length >= 8 } ?: return false
        sessions.remove(k); saveSessions()
        Access.sec(by, "browser signed out ($id)")
        return true
    }

    fun sessionsJson(current: String?): JSONArray {
        val cur = current?.let { SecRules.sha256(it) }
        val now = System.currentTimeMillis()
        return JSONArray().also { a ->
            sessions.entries.sortedByDescending { it.value.seen }.forEach { (k, s) ->
                a.put(JSONObject().put("id", k.take(8)).put("ip", s.ip).put("ua", s.ua).put("created", s.created).put("seen", s.seen)
                    .put("state", SecRules.sessionState(now, s.created, s.seen, s.authAt).name.lowercase()).put("current", k == cur))
            }
        }
    }

    fun statusJson(): JSONObject = JSONObject().put("passSet", passSet).put("pinSet", pinSet).put("passMin", SecRules.PASS_MIN)

    // ------------------------------------------------------------------------------------------ "screen shared" badge

    private val watchers = ConcurrentHashMap<Long, String>()
    private var nextId = 1L

    @Synchronized
    fun watchStart(who: String): Long {
        val id = nextId++
        watchers[id] = who
        updateBadge()
        return id
    }

    /** The browser told us its name ("Moh · Chrome"): the badge shows it instead of the bare address. */
    fun watchRename(id: Long, who: String) { if (watchers.containsKey(id)) { watchers[id] = who; updateBadge() } }

    fun watchEnd(id: Long) { watchers.remove(id); updateBadge() }

    fun watching(): Boolean = watchers.isNotEmpty()

    /** Number of live viewers, as Compose state (the "End this session" button shows while > 0). */
    var watchCount by androidx.compose.runtime.mutableIntStateOf(0); private set

    fun updateBadge() {
        val n = watchers.size
        main.post { watchCount = n }
        val names = watchers.values.toSet()
        if (names.isEmpty() || !Settings.bool("shareBadge")) { Notice.badge(null); return }
        Notice.badge(Tri("● الشاشة مشاركة: %s", "● Screen shared: %s", "● Bildschirm geteilt: %s").get(Settings.lang()).format(names.joinToString(", ").take(80)))
    }
}
