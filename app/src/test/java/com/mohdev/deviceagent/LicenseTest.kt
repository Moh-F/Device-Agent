// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.LicPayload
import com.mohdev.deviceagent.core.LicRules
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64

/** Same cases as FA IPTV (app/src/test/.../LicenseTest.kt) and its dashboard/test/license.test.js. */
class LicenseTest {
    private val priv = Ed25519PrivateKeyParameters(SecureRandom())
    private val pub = Base64.getEncoder().encodeToString(priv.generatePublicKey().encoded)
    private val b64u = Base64.getUrlEncoder().withoutPadding()
    private val now = 1_765_400_000_000L
    private val day = 86_400_000L
    private val fp = LicRules.hashId("wv:00112233")

    /** signed the way the server does it: Ed25519 over the JSON text */
    private fun token(o: JSONObject): String {
        val text = o.toString().toByteArray()
        val s = Ed25519Signer(); s.init(true, priv); s.update(text, 0, text.size)
        return b64u.encodeToString(text) + "." + b64u.encodeToString(s.generateSignature())
    }
    private fun payload(st: String = "trial", exp: Long = now + 7 * day, app: String = "device-agent") = JSONObject()
        .put("v", 1).put("app", app).put("fp", fp).put("pub", LicRules.pubId(fp)).put("st", st).put("exp", exp)
        .put("grace", 7 * day).put("iat", now).put("off", now + 14 * day).put("plan", JSONObject.NULL).put("key", "ABCDEFGH12345678")

    @Test fun ids() {
        assertEquals(64, fp.length)
        assertEquals("FA-A46E-5D2B", LicRules.pubId("a46e5d2b" + fp.drop(8)))
        assertEquals("", LicRules.pubId(""))
        // the salt is this app's own: the same device has another number in FA IPTV
        val md = java.security.MessageDigest.getInstance("SHA-256").digest("device-agent-lic-v1:wv:00112233".toByteArray())
        assertEquals(md.joinToString("") { "%02x".format(it) }, fp)
        assertEquals("ABCD-EFGH-1234-5678", LicRules.fmtKey("ABCDEFGH12345678"))
    }

    @Test fun base64() {
        val r = SecureRandom()
        for (n in 0..70) {
            val b = ByteArray(n).also { r.nextBytes(it) }
            assertArrayEquals(b, LicRules.b64(Base64.getEncoder().encodeToString(b)))
            assertArrayEquals(b, LicRules.b64(b64u.encodeToString(b)))
        }
        assertNull(LicRules.b64("ab\$c"))
    }

    @Test fun verify() {
        val ok = LicRules.verify(token(payload()), fp, pub)
        assertNotNull(ok)
        assertEquals("trial", ok!!.st)
        assertNull(ok.plan)
        assertEquals("ABCDEFGH12345678", ok.key)
        assertNull("another device", LicRules.verify(token(payload()), LicRules.hashId("wv:other"), pub))
        assertNull("another app (an FA IPTV licence)", LicRules.verify(token(payload(app = "fa-iptv")), fp, pub))
        assertNull("no public key", LicRules.verify(token(payload()), fp, ""))
        val parts = token(payload()).split('.')
        val fake = JSONObject(String(Base64.getUrlDecoder().decode(parts[0]))).put("st", "active")
        assertNull("changed payload", LicRules.verify(b64u.encodeToString(fake.toString().toByteArray()) + "." + parts[1], fp, pub))
        assertNull("garbage", LicRules.verify("abc", fp, pub))
        assertNull("garbage 2", LicRules.verify("a.b", fp, pub))
    }

    private fun p(st: String, exp: Long) = LicPayload("device-agent", fp, st, exp, 7 * day, now, now + 14 * day, null, null)
    private fun d(q: LicPayload?, at: Long, first: Long = 0) = LicRules.decide(q, at, 0, first).let { listOf(it.st, it.allowed, it.days) }

    @Test fun rules() {
        val trial = p("trial", now + 7 * day)
        assertEquals(listOf("trial", true, 6), d(trial, now + day))
        assertEquals(listOf("expired", false, 0), d(trial, now + 8 * day))
        assertEquals("clock turned back", listOf("trial", true, 7), d(trial, now - 30 * day))
        assertEquals("offline too long", listOf("needcheck", false, 0), d(trial, now + 15 * day))
        val active = p("active", now + 30 * day).copy(off = now + 60 * day)
        assertEquals(listOf("grace", true, 6), d(active, now + 31 * day))
        assertEquals(listOf("expired", false, 0), d(active, now + 38 * day))
        assertEquals("system off never locks", listOf("off", true, 0), d(p("off", 0), now + 100 * day))
        assertEquals(listOf("blocked", false, 0), d(p("blocked", 0), now))
        assertEquals("never checked, new install", listOf("unknown", true, 0), d(null, now, now - day))
        assertEquals("never checked for days", listOf("needcheck", false, 0), d(null, now, now - 4 * day))
    }
}
