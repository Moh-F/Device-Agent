// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.Cmd
import com.mohdev.deviceagent.core.Ws
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress

class WsNetTest {
    @Test fun acceptKeyMatchesRfc6455Example() {
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", Ws.acceptKey("dGhlIHNhbXBsZSBub25jZQ=="))
    }

    @Test fun serverFrameLengths() {
        for (n in listOf(0, 125, 126, 65535, 65536, 200_000)) {
            val o = ByteArrayOutputStream()
            val a = ByteArray(n / 2) { 1 }; val b = ByteArray(n - n / 2) { 2 }
            Ws.write(o, Ws.BINARY, a, b)
            val f = Ws.read(ByteArrayInputStream(o.toByteArray()), 1 shl 20)!!
            assertEquals(Ws.BINARY, f.opcode)
            assertArrayEquals(a + b, f.payload)
        }
    }

    @Test fun readsMaskedClientText() {
        val text = "{\"key\":\"DPAD_UP\"}".toByteArray()
        val mask = byteArrayOf(0x12, 0x34, 0x56, 0x78)
        val frame = byteArrayOf(0x81.toByte(), (0x80 or text.size).toByte()) + mask + ByteArray(text.size) { (text[it].toInt() xor mask[it and 3].toInt()).toByte() }
        val f = Ws.read(ByteArrayInputStream(frame))!!
        assertEquals(Ws.TEXT, f.opcode)
        assertEquals(String(text), String(f.payload))
        assertNull(Ws.read(ByteArrayInputStream(ByteArray(0))))
    }

    private fun ok(ip: String) = Cmd.allowedClient(InetAddress.getByName(ip).address)

    @Test fun onlyHomeAndTailscaleClients() {
        for (ip in listOf("127.0.0.1", "192.168.178.20", "10.0.0.5", "172.20.1.1", "100.101.102.103", "169.254.1.2", "::1", "fd7a:115c:a1e0::1", "fe80::1"))
            assertTrue(ip, ok(ip))
        for (ip in listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "100.63.255.255", "2001:4860::8888", "1.1.1.1"))
            assertFalse(ip, ok(ip))
        assertTrue(Cmd.allowedClient(ByteArray(10) + byteArrayOf(-1, -1, 192.toByte(), 168.toByte(), 1, 2)))   // ::ffff:192.168.1.2
        assertFalse(Cmd.allowedClient(ByteArray(10) + byteArrayOf(-1, -1, 8, 8, 8, 8)))
        assertTrue(Cmd.isTailscale(InetAddress.getByName("100.64.0.1").address))
        assertFalse(Cmd.isTailscale(InetAddress.getByName("192.168.0.1").address))
    }

    @Test fun maskedClientFrameRoundTrip() {
        for (n in listOf(0, 5, 125, 126, 70_000)) {
            val payload = ByteArray(n) { (it * 7).toByte() }
            val bo = ByteArrayOutputStream()
            Ws.writeMasked(bo, Ws.TEXT, payload)
            val f = Ws.read(ByteArrayInputStream(bo.toByteArray()), 1 shl 20)!!
            assertEquals(Ws.TEXT, f.opcode)
            assertArrayEquals(payload, f.payload)
        }
    }

    @Test fun clientHandshakeChecksStatus() {
        val ok = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n\r\n"
        Ws.clientHandshake(ByteArrayOutputStream(), ByteArrayInputStream(ok.toByteArray()), "tv:8001", "/api")
        val bad = "HTTP/1.1 403 Forbidden\r\n\r\n"
        assertTrue(runCatching { Ws.clientHandshake(ByteArrayOutputStream(), ByteArrayInputStream(bad.toByteArray()), "tv:8001", "/api") }.isFailure)
    }
}

