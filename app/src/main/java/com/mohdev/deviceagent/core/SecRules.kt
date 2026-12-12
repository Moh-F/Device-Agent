// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure rules of the security layer (no Android APIs, unit-tested): secret hashing, lockout after wrong tries,
 * browser sessions, what a remote helper may do at each level, and trusted-helper entries.
 */
object SecRules {
    const val PIN_MIN = 4
    const val PIN_MAX = 8
    const val PASS_MIN = 8
    const val PASS_MAX = 128
    /** PBKDF2 rounds. The PIN is short anyway (the lockout protects it); kept low enough for a Fire TV Stick. */
    const val ITER_PIN = 20_000
    const val ITER_PASS = 60_000

    /** Browser session: password again after 7 days without use or 30 days after the last login; forgotten after a year. */
    const val IDLE_MS = 7L * 86_400_000
    const val AUTH_MS = 30L * 86_400_000
    const val MAX_MS = 365L * 86_400_000

    fun pinValid(p: String) = p.length in PIN_MIN..PIN_MAX && p.all { it in '0'..'9' }
    fun passValid(p: String) = p.length in PASS_MIN..PASS_MAX

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    fun unhex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    fun random(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }
    fun sha256(s: String): String = hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))

    /** PBKDF2-HMAC-SHA256 (RFC 8018), written out because the JCA name only exists from Android 8. */
    fun pbkdf2(pass: ByteArray, salt: ByteArray, iter: Int, len: Int = 32): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        require(pass.isNotEmpty()) { "empty secret" }
        mac.init(SecretKeySpec(pass, "HmacSHA256"))
        val out = ByteArray(len)
        var block = 1
        var off = 0
        while (off < len) {
            mac.update(salt)
            mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            var u = mac.doFinal()
            val t = u.copyOf()
            for (i in 1 until iter) {
                u = mac.doFinal(u)
                for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
            }
            val n = minOf(t.size, len - off)
            System.arraycopy(t, 0, out, off, n)
            off += n; block++
        }
        return out
    }

    /** "pbkdf2$<rounds>$<salt hex>$<hash hex>" */
    fun hash(secret: String, iter: Int, salt: ByteArray = random(16)): String =
        "pbkdf2$$iter$${hex(salt)}$${hex(pbkdf2(secret.toByteArray(), salt, iter))}"

    fun verify(secret: String, stored: String?): Boolean {
        val p = stored?.split('$') ?: return false
        if (p.size != 4 || p[0] != "pbkdf2") return false
        val iter = p[1].toIntOrNull()?.takeIf { it in 1..1_000_000 } ?: return false
        val want = runCatching { unhex(p[3]) }.getOrNull() ?: return false
        val got = pbkdf2(secret.toByteArray(), runCatching { unhex(p[2]) }.getOrNull() ?: return false, iter, want.size)
        return MessageDigest.isEqual(want, got)
    }

    /** Waiting time after [fails] wrong tries in a row: free for 4, then 30 s doubling up to 1 hour. */
    fun lockMs(fails: Int): Long = if (fails < 5) 0L else minOf(30_000L shl minOf(fails - 5, 7), 3_600_000L)

    // ------------------------------------------------------------------------------------------ sessions

    enum class SessionState { GONE, PAIRED, OK }

    /** PAIRED = a browser this device knows, but it must enter the password again (no link needed). */
    fun sessionState(now: Long, created: Long, seen: Long, authAt: Long): SessionState = when {
        now - created > MAX_MS -> SessionState.GONE
        now - authAt > AUTH_MS || now - seen > IDLE_MS -> SessionState.PAIRED
        else -> SessionState.OK
    }

    /** Value of one cookie from a Cookie header. */
    fun cookie(header: String?, name: String): String? = header?.split(';')?.map { it.trim() }
        ?.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }

    // ------------------------------------------------------------------------------------------ helpers

    /** What a remote helper (internet relay) may do. Chosen by the owner in the consent dialog. */
    enum class Level(val id: String) {
        VIEW("view"), CONTROL("control"), APPS("apps");
        companion object { fun of(s: String?): Level = entries.firstOrNull { it.id == s } ?: CONTROL }
    }

    private val viewGet = setOf("/", "/jmuxer.js", "/api/me", "/api/info", "/api/apps", "/api/app/icon", "/api/screenshot",
        "/api/schema", "/api/settings", "/api/license", "/api/samsung", "/ws")
    private val controlGet = setOf("/api/log", "/stream", "/api/tools", "/api/clipboard")
    private val controlPost = setOf("/api/input", "/api/quick", "/api/message", "/api/control", "/api/samsung", "/api/power", "/api/tools", "/api/clipboard")
    private val appsGet = setOf("/api/android-settings", "/download")
    private val appsPost = setOf("/api/app", "/api/install", "/api/android-settings")   // "/api/install" = DeviceApi.INSTALL_PATH

    /**
     * Helpers never reach: token, security, password/PIN, settings changes, shell, ADB, setup, relay.
     * VIEW = see the screen and read; CONTROL = + remote, messages, quick buttons; APPS = + install / remove apps.
     */
    fun helperAllows(level: Level, method: String, path: String): Boolean {
        val get = method == "GET"
        val post = method == "POST"
        if (get && path in viewGet) return true
        if (level == Level.VIEW) return false
        if ((get && path in controlGet) || (post && path in controlPost)) return true
        if (level == Level.CONTROL) return false
        return (get && path in appsGet) || (post && path in appsPost)
    }

    /** Device-to-device calls that keep working with the link token alone once a password is set. */
    fun machinePath(method: String, path: String): Boolean =
        (method == "POST" && path == "/api/relay") || (method == "GET" && path == "/api/license")

    /** A person trusted with "always allow": hid, name, level, valid until (ms). */
    data class Trusted(val hid: String, val name: String, val level: Level, val until: Long) {
        fun encode() = "$hid\t$name\t${level.id}\t$until"
    }

    /** Old entries (0.8.x: "hid\tname") get the full level of that time and [days] from now. */
    fun parseTrusted(s: String, now: Long, days: Int): Trusted? {
        val p = s.split('\t')
        if (p.isEmpty() || p[0].isEmpty()) return null
        val until = p.getOrNull(3)?.toLongOrNull() ?: (now + days * 86_400_000L)
        return Trusted(p[0], p.getOrElse(1) { "?" }, if (p.size >= 3) Level.of(p[2]) else Level.APPS, until)
    }
}
