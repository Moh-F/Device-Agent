// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

/**
 * Pure helpers (no Android APIs, unit-tested) that turn browser input into SAFE shell commands.
 * Every value that reaches the device shell goes through a validator here or through [q].
 */
object Cmd {
    private val pkgRe = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private val keyRe = Regex("^[A-Za-z0-9_.:\\-]{1,128}$")
    private val keyNameRe = Regex("^KEYCODE_[A-Z0-9_]{1,40}$")
    val namespaces = listOf("system", "secure", "global")

    /** Single-quotes [s] for /system/bin/sh: abc'd -> 'abc'\''d'. Strips NUL. */
    fun q(s: String): String = "'" + s.replace("\u0000", "").replace("'", "'\\''") + "'"

    fun validPkg(s: String?): Boolean = s != null && s.length <= 255 && pkgRe.matches(s)
    fun validNs(s: String?): Boolean = s != null && s in namespaces
    fun validSettingKey(s: String?): Boolean = s != null && keyRe.matches(s)
    fun validSamsungKey(s: String?): Boolean = s != null && Regex("^KEY_[A-Z0-9_]{1,30}$").matches(s)
    fun validSamsungApp(s: String?): Boolean = s != null && Regex("^[A-Za-z0-9._-]{1,64}$").matches(s)

    /** Accepts a number (0..999) or KEYCODE_NAME. Returns the argument for "input keyevent" or null. */
    fun keyArg(s: String?): String? {
        if (s == null) return null
        val t = s.trim()
        t.toIntOrNull()?.let { return if (it in 0..999) it.toString() else null }
        val n = if (t.startsWith("KEYCODE_")) t else "KEYCODE_" + t.uppercase()
        return if (keyNameRe.matches(n)) n else null
    }

    /** "input text" treats %s as space and does not accept a literal space. ASCII only (Android limitation). */
    fun inputText(s: String): String? {
        val t = s.take(500)
        if (t.isEmpty() || t.any { it.code < 32 || it.code > 126 }) return null
        return "input text " + q(t.replace("%", "\\%").replace(" ", "%s"))
    }

    private val relayKeyRe = Regex("^input keyevent (--longpress )?(KEYCODE_[A-Z0-9_]{1,40}|[0-9]{1,3})$")
    private val relayPosRe = Regex("^input (tap [0-9]{1,5} [0-9]{1,5}|swipe [0-9]{1,5} [0-9]{1,5} [0-9]{1,5} [0-9]{1,5} [0-9]{1,5})$")
    private val relayTextRe = Regex("^input text '([^']|'\\\\''){1,1200}'$")

    /** A relay only forwards the input commands the agent itself builds (keyevent, tap, swipe, quoted text). */
    fun relayCommandOk(cmd: String): Boolean =
        relayKeyRe.matches(cmd) || relayPosRe.matches(cmd) || (relayTextRe.matches(cmd) && !cmd.contains('\n'))

    /**
     * Turns one of the agent's own input commands into a line for [Injector] (fast path, no new process per key):
     * "k <code> <0|1 long>", "t x y", "s x1 y1 x2 y2 ms", "x <base64 utf-8 text>". [keyCode] maps KEYCODE_NAME -> number.
     */
    fun injectLine(cmd: String, keyCode: (String) -> Int?): String? {
        if (!relayCommandOk(cmd)) return null
        val p = cmd.removePrefix("input ")
        return when {
            p.startsWith("keyevent ") -> {
                val long = p.contains("--longpress ")
                val arg = p.substringAfterLast(' ')
                val code = arg.toIntOrNull() ?: keyCode(arg)?.takeIf { it > 0 } ?: return null
                "k $code ${if (long) 1 else 0}"
            }
            p.startsWith("tap ") -> "t " + p.removePrefix("tap ")
            p.startsWith("swipe ") -> "s " + p.removePrefix("swipe ")
            p.startsWith("text '") -> {
                val raw = p.removePrefix("text ").removeSurrounding("'").replace("'\\''", "'")
                val text = raw.replace("%s", " ").replace("\\%", "%")
                "x " + base64(text.toByteArray(Charsets.UTF_8))
            }
            else -> null
        }
    }

    /** Relay target: private IPv4 (10/8, 172.16/12, 192.168/16) or Tailscale (100.64/10), optional :port. */
    fun relayTarget(s: String?): Pair<String, Int>? {
        val m = Regex("^([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})(?::([0-9]{1,5}))?$").matchEntire(s?.trim() ?: return null) ?: return null
        val o = (1..4).map { m.groupValues[it].toInt() }
        if (o.any { it > 255 }) return null
        val port = m.groupValues[5].ifEmpty { "5555" }.toInt()
        if (port !in 1..65535) return null
        val ok = o[0] == 10 || (o[0] == 172 && o[1] in 16..31) || (o[0] == 192 && o[1] == 168) || (o[0] == 100 && o[1] in 64..127)
        return if (ok) o.joinToString(".") to port else null
    }

    /** "http://192.168.1.20:8765/?token=abc" (the relay agent's own link) -> base URL and token. */
    fun relayLink(s: String?): Pair<String, String>? {
        val m = Regex("^(https?://[A-Za-z0-9.:\\[\\]-]+)/?\\?(?:.*&)?token=([A-Za-z0-9]{10,100}).*$").matchEntire(s?.trim() ?: return null) ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    fun settingsGet(ns: String, key: String) = "settings get $ns ${q(key)}"
    fun settingsPut(ns: String, key: String, value: String) = "settings put $ns ${q(key)} ${q(value)}"
    fun settingsDelete(ns: String, key: String) = "settings delete $ns ${q(key)}"
    fun settingsList(ns: String) = "settings list $ns"

    /** "a=b\nc=d=e" -> {a: b, c: d=e}. Ignores lines without '='. */
    fun parseSettingsList(out: String): Map<String, String> {
        val m = sortedMapOf<String, String>()
        for (raw in out.lineSequence()) {
            val l = raw.trimEnd('\r')
            val i = l.indexOf('=')
            if (i > 0) m[l.substring(0, i)] = l.substring(i + 1)
        }
        return m
    }

    /** Splits the output of "cmd; echo __rc=$?" into (exitCode, text). */
    fun parseRc(txt: String): Pair<Int, String> {
        val i = txt.lastIndexOf("__rc=")
        if (i < 0) return 1 to txt.replace("\r\n", "\n").trim()
        val rc = txt.substring(i + 5).trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 1
        return rc to txt.substring(0, i).replace("\r\n", "\n").trim()
    }

    /** "[ro.x]: [y]" lines (getprop) -> map. */
    fun parseProps(out: String): Map<String, String> {
        val re = Regex("^\\[(.+?)]: \\[(.*)]$")
        val m = sortedMapOf<String, String>()
        out.lineSequence().forEach { l -> re.find(l.trim())?.let { m[it.groupValues[1]] = it.groupValues[2] } }
        return m
    }

    /** "package:com.a.b" lines (pm list packages) -> package names. */
    fun parsePackages(out: String): List<String> =
        out.lineSequence().map { it.trim() }.filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").substringAfterLast('=') }.filter { validPkg(it) }.toList()

    /**
     * Clients allowed to reach the agent: loopback, private LAN (10/8, 172.16/12, 192.168/16), link-local,
     * Tailscale / CGNAT (100.64.0.0/10) and IPv6 unique-local (fc00::/7, Tailscale uses fd7a:115c:a1e0::/48).
     */
    fun allowedClient(a: ByteArray): Boolean {
        fun u(i: Int) = a[i].toInt() and 0xff
        if (a.size == 16) {
            val mapped = (0 until 10).all { a[it].toInt() == 0 } && u(10) == 0xff && u(11) == 0xff
            if (mapped) return allowedClient(a.copyOfRange(12, 16))
            if ((0 until 15).all { a[it].toInt() == 0 } && u(15) == 1) return true      // ::1
            return (u(0) and 0xfe) == 0xfc || (u(0) == 0xfe && (u(1) and 0xc0) == 0x80) // ULA, link-local
        }
        if (a.size != 4) return false
        return u(0) == 127 || u(0) == 10 || (u(0) == 172 && u(1) in 16..31) || (u(0) == 192 && u(1) == 168) ||
            (u(0) == 169 && u(1) == 254) || (u(0) == 100 && (u(1) and 0xc0) == 64)
    }

    fun isTailscale(a: ByteArray): Boolean = a.size == 4 && (a[0].toInt() and 0xff) == 100 && (a[1].toInt() and 0xc0) == 64

    /** Standard base64 (no line breaks). java.util.Base64 needs API 26; minSdk is 24. */
    fun base64(b: ByteArray): String {
        val a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder((b.size + 2) / 3 * 4)
        var i = 0
        while (i < b.size) {
            val n = (b[i].toInt() and 0xff shl 16) or
                ((if (i + 1 < b.size) b[i + 1].toInt() and 0xff else 0) shl 8) or
                (if (i + 2 < b.size) b[i + 2].toInt() and 0xff else 0)
            sb.append(a[n shr 18 and 63]).append(a[n shr 12 and 63])
            sb.append(if (i + 1 < b.size) a[n shr 6 and 63] else '=')
            sb.append(if (i + 2 < b.size) a[n and 63] else '=')
            i += 3
        }
        return sb.toString()
    }
}
