// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.max

/** What the licence server signed for this device (Moh-F/FA-IPTV, dashboard/src/license.js). */
data class LicPayload(
    val app: String, val fp: String, val st: String, val exp: Long, val grace: Long, val iat: Long, val off: Long,
    val plan: String?, val key: String?,
)

/** What the agent may do now. st: unknown | needcheck | off | trial | active | grace | expired | blocked */
data class LicState(val st: String, val allowed: Boolean, val days: Int, val warn: Boolean)

/** Why a licence call failed: code | used | key | limit | wait | sign | net | unknown (+ the move limit) */
class LicError(val error: String, val limit: Int = 0) : Exception(error)

/**
 * The pure rules of the per-device licence, the same as FA IPTV (core/License.kt there): no Android here, so the unit
 * tests run on the JVM (LicenseTest).
 */
object LicRules {
    const val APP = "device-agent"
    private const val SALT = "device-agent-lic-v1:"
    const val DAY = 86_400_000L
    /** a device that never reached the licence server keeps working this long */
    const val NO_TOKEN_DAYS = 3

    fun hashId(id: String): String =
        MessageDigest.getInstance("SHA-256").digest((SALT + id).toByteArray()).joinToString("") { "%02x".format(it) }

    /** The public device number: the server builds it the same way (pubId in license.js). */
    fun pubId(fp: String) = if (fp.length < 8) "" else "FA-" + fp.take(4).uppercase() + "-" + fp.substring(4, 8).uppercase()

    fun fmtKey(k: String?) = k.orEmpty().chunked(4).joinToString("-")

    /** base64 and base64url, with or without padding (java.util.Base64 needs API 26, the agent runs on 24). */
    fun b64(s: String): ByteArray? {
        val alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = java.io.ByteArrayOutputStream()
        var buf = 0; var bits = 0
        for (c0 in s.trim().trimEnd('=')) {
            val c = when (c0) { '-' -> '+'; '_' -> '/'; else -> c0 }
            val v = alpha.indexOf(c)
            if (v < 0) return null
            buf = (buf shl 6) or v; bits += 6
            if (bits >= 8) { bits -= 8; out.write((buf shr bits) and 0xff) }
        }
        return out.toByteArray()
    }

    /** Checks the signature and that the token is for this app and this device. */
    fun verify(token: String?, fp: String, pub: String): LicPayload? {
        if (token.isNullOrBlank() || pub.isBlank()) return null
        val parts = token.split('.')
        if (parts.size != 2) return null
        return runCatching {
            val msg = b64(parts[0])!!
            val sig = b64(parts[1])!!
            val key = b64(pub)!!
            if (sig.size != 64 || key.size != 32) return null
            val v = Ed25519Signer()
            v.init(false, Ed25519PublicKeyParameters(key, 0))
            v.update(msg, 0, msg.size)
            if (!v.verifySignature(sig)) return null
            val o = JSONObject(String(msg, Charsets.UTF_8))
            fun opt(k: String) = if (o.isNull(k)) null else o.optString(k).takeIf { it.isNotBlank() }
            LicPayload(o.optString("app"), o.optString("fp"), o.optString("st"), o.optLong("exp"), o.optLong("grace"),
                o.optLong("iat"), o.optLong("off"), opt("plan"), opt("key"))
                .takeIf { it.app == APP && it.fp == fp }
        }.getOrNull()
    }

    /** The clock is never trusted before the last server time seen, so turning the date back does not help. */
    fun decide(p: LicPayload?, now0: Long, seen: Long, first: Long): LicState {
        val now = max(now0, max(seen, p?.iat ?: 0))
        if (p == null) {
            val ok = first == 0L || now - first < NO_TOKEN_DAYS * DAY
            return LicState(if (ok) "unknown" else "needcheck", ok, 0, !ok)
        }
        fun days(until: Long) = ceil((until - now) / DAY.toDouble()).toInt()
        if (p.st == "off") return LicState("off", true, 0, false)
        if (now > p.off) return LicState("needcheck", false, 0, true)
        if (p.st == "blocked") return LicState("blocked", false, 0, true)
        if (p.st == "trial" || p.st == "active") {
            if (now < p.exp) { val d = days(p.exp); return LicState(p.st, true, d, d <= if (p.st == "trial") 3 else 14) }
            if (p.st == "active" && now < p.exp + p.grace) return LicState("grace", true, days(p.exp + p.grace), true)
            return LicState("expired", false, 0, true)
        }
        if (p.st == "grace" && now < p.exp + p.grace) return LicState("grace", true, days(p.exp + p.grace), true)
        return LicState("expired", false, 0, true)
    }
}
