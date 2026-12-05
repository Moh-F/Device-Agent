// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.Access
import org.junit.Assert.assertEquals
import org.junit.Test

class AccessTest {
    private fun ip(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test fun classifiesClients() {
        assertEquals("tailscale", Access.where(ip(100, 101, 2, 3)))
        assertEquals("lan", Access.where(ip(192, 168, 178, 20)))
        assertEquals("local", Access.where(ip(127, 0, 0, 1)))
    }

    @Test fun keepsNewestFirstAndCaps() {
        repeat(205) { Access.add("10.0.0.$it", "POST /api/input") }
        val a = Access.json()
        assertEquals(200, a.length())
        assertEquals("10.0.0.204", a.getJSONObject(0).getString("ip"))
    }
}
