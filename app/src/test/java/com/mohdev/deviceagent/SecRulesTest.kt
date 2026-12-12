// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.SecRules
import com.mohdev.deviceagent.core.SecRules.Level
import com.mohdev.deviceagent.core.SecRules.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecRulesTest {
    @Test fun pbkdf2MatchesRfcVectors() {
        // PBKDF2-HMAC-SHA256 test vectors (RFC 7914 section 11 / widely published)
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
            SecRules.hex(SecRules.pbkdf2("password".toByteArray(), "salt".toByteArray(), 1, 32)))
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a",
            SecRules.hex(SecRules.pbkdf2("password".toByteArray(), "salt".toByteArray(), 4096, 32)))
        assertEquals("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            SecRules.hex(SecRules.pbkdf2("passwd".toByteArray(), "salt".toByteArray(), 1, 64)))
    }

    @Test fun hashAndVerify() {
        val h = SecRules.hash("1234", 1000)
        assertTrue(h.startsWith("pbkdf2$1000$"))
        assertTrue(SecRules.verify("1234", h))
        assertFalse(SecRules.verify("1235", h))
        assertFalse(SecRules.verify("1234", null))
        assertFalse(SecRules.verify("1234", "garbage"))
        assertFalse(SecRules.verify("1234", "pbkdf2$0$00$00"))
        // a new salt each time
        assertFalse(h == SecRules.hash("1234", 1000))
    }

    @Test fun pinAndPasswordRules() {
        assertTrue(SecRules.pinValid("1234")); assertTrue(SecRules.pinValid("12345678"))
        assertFalse(SecRules.pinValid("123")); assertFalse(SecRules.pinValid("123456789")); assertFalse(SecRules.pinValid("12a4"))
        assertFalse(SecRules.passValid("short")); assertTrue(SecRules.passValid("long enough"))
    }

    @Test fun lockoutGrows() {
        for (f in 0..4) assertEquals(0L, SecRules.lockMs(f))
        assertEquals(30_000L, SecRules.lockMs(5))
        assertEquals(60_000L, SecRules.lockMs(6))
        assertEquals(3_600_000L, SecRules.lockMs(50))
    }

    @Test fun sessions() {
        val d = 86_400_000L
        assertEquals(SessionState.OK, SecRules.sessionState(10 * d, 9 * d, 10 * d, 9 * d))
        assertEquals(SessionState.PAIRED, SecRules.sessionState(20 * d, 1 * d, 12 * d, 12 * d))   // 8 days unused
        assertEquals(SessionState.PAIRED, SecRules.sessionState(40 * d, 1 * d, 40 * d, 5 * d))    // login 35 days ago
        assertEquals(SessionState.GONE, SecRules.sessionState(400 * d, 1 * d, 400 * d, 399 * d))
    }

    @Test fun cookieHeader() {
        assertEquals("abc", SecRules.cookie("x=1; das=abc; y=2", "das"))
        assertEquals("abc", SecRules.cookie("das=abc", "das"))
        assertNull(SecRules.cookie("dasx=abc", "das"))
        assertNull(SecRules.cookie(null, "das"))
        assertNull(SecRules.cookie("das=", "das"))
    }

    @Test fun helperLevels() {
        assertTrue(SecRules.helperAllows(Level.VIEW, "GET", "/ws"))
        assertTrue(SecRules.helperAllows(Level.VIEW, "GET", "/api/me"))
        assertFalse(SecRules.helperAllows(Level.VIEW, "POST", "/api/input"))
        assertTrue(SecRules.helperAllows(Level.CONTROL, "POST", "/api/input"))
        assertFalse(SecRules.helperAllows(Level.CONTROL, "POST", "/api/install"))
        assertTrue(SecRules.helperAllows(Level.APPS, "POST", "/api/install"))
        assertTrue(SecRules.helperAllows(Level.APPS, "POST", "/api/app"))
        // quick tools and the clipboard are control, never view-only
        for (p in listOf("/api/tools", "/api/clipboard")) for (m in listOf("GET", "POST")) {
            assertFalse("view $m $p", SecRules.helperAllows(Level.VIEW, m, p))
            assertTrue("control $m $p", SecRules.helperAllows(Level.CONTROL, m, p))
        }
        for (l in Level.entries) for ((m, p) in listOf("POST" to "/api/token", "POST" to "/api/security", "GET" to "/api/security", "POST" to "/api/settings",
                "POST" to "/api/shell", "POST" to "/api/adb", "POST" to "/api/setup", "POST" to "/api/relay", "POST" to "/api/login")) {
            assertFalse("$l $m $p", SecRules.helperAllows(l, m, p))
        }
        assertEquals(Level.CONTROL, Level.of("nonsense"))
        assertEquals(Level.VIEW, Level.of("view"))
    }

    @Test fun machinePaths() {
        assertTrue(SecRules.machinePath("POST", "/api/relay"))
        assertTrue(SecRules.machinePath("GET", "/api/license"))
        assertFalse(SecRules.machinePath("GET", "/"))
        assertFalse(SecRules.machinePath("POST", "/api/input"))
    }

    @Test fun trustedEntries() {
        val now = 1_000_000L
        val t = SecRules.Trusted("h1", "Ali", Level.VIEW, now + 5)
        assertEquals(t, SecRules.parseTrusted(t.encode(), now, 30))
        val old = SecRules.parseTrusted("h2\tSara", now, 30)!!   // 0.8.x entry
        assertEquals(Level.APPS, old.level)
        assertEquals(now + 30 * 86_400_000L, old.until)
        assertNull(SecRules.parseTrusted("", now, 30))
    }
}
