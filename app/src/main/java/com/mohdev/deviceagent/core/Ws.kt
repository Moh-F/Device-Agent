// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Minimal RFC 6455 WebSocket framing (server side). Pure JVM, unit-tested. */
object Ws {
    const val TEXT = 1; const val BINARY = 2; const val CLOSE = 8; const val PING = 9; const val PONG = 10
    private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

    class Frame(val opcode: Int, val payload: ByteArray)

    fun acceptKey(clientKey: String): String =
        Cmd.base64(MessageDigest.getInstance("SHA-1").digest((clientKey.trim() + GUID).toByteArray(Charsets.US_ASCII)))

    fun handshake(clientKey: String): ByteArray =
        ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: ${acceptKey(clientKey)}\r\n\r\n").toByteArray(Charsets.ISO_8859_1)

    /** Unmasked server frame. [parts] are written back to back (avoids copying large video frames). */
    fun write(out: OutputStream, opcode: Int, vararg parts: ByteArray) {
        val len = parts.sumOf { it.size.toLong() }
        val h = when {
            len < 126 -> byteArrayOf((0x80 or opcode).toByte(), len.toByte())
            len < 65536 -> byteArrayOf((0x80 or opcode).toByte(), 126, (len shr 8).toByte(), len.toByte())
            else -> ByteArray(10).also { b ->
                b[0] = (0x80 or opcode).toByte(); b[1] = 127
                for (i in 0 until 8) b[2 + i] = (len shr (56 - 8 * i)).toByte()
            }
        }
        out.write(h)
        for (p in parts) out.write(p)
        out.flush()
    }

    /** Reads one (possibly masked) frame; fragmented messages are not used by browsers for small text. */
    fun read(input: InputStream, maxLen: Int = 1 shl 20): Frame? {
        val d = DataInputStream(input)
        val b0 = d.read(); if (b0 < 0) return null
        val b1 = d.readUnsignedByte()
        var len = (b1 and 0x7f).toLong()
        if (len == 126L) len = d.readUnsignedShort().toLong() else if (len == 127L) len = d.readLong()
        if (len < 0 || len > maxLen) throw IllegalStateException("frame too large: $len")
        val mask = if (b1 and 0x80 != 0) ByteArray(4).also { d.readFully(it) } else null
        val p = ByteArray(len.toInt()); d.readFully(p)
        if (mask != null) for (i in p.indices) p[i] = (p[i].toInt() xor mask[i and 3].toInt()).toByte()
        return Frame(b0 and 0x0f, p)
    }

    // ---------------------------------------------------------------- client side (Samsung TV remote API)

    /** Client frame: payload masked with a random key as RFC 6455 requires from clients. */
    fun writeMasked(out: OutputStream, opcode: Int, payload: ByteArray, rnd: java.util.Random = java.security.SecureRandom()) {
        val len = payload.size
        val h = java.io.ByteArrayOutputStream()
        h.write(0x80 or opcode)
        when {
            len < 126 -> h.write(0x80 or len)
            len < 65536 -> { h.write(0x80 or 126); h.write(len shr 8); h.write(len and 0xff) }
            else -> { h.write(0x80 or 127); for (i in 0 until 8) h.write(((len.toLong() shr (56 - 8 * i)) and 0xff).toInt()) }
        }
        val mask = ByteArray(4).also { rnd.nextBytes(it) }
        h.write(mask)
        val m = ByteArray(len) { (payload[it].toInt() xor mask[it and 3].toInt()).toByte() }
        out.write(h.toByteArray()); out.write(m); out.flush()
    }

    /** Sends the client upgrade request and checks for "101". [hostPort] goes into the Host header. */
    fun clientHandshake(out: OutputStream, input: InputStream, hostPort: String, path: String) {
        val key = Cmd.base64(ByteArray(16).also { java.security.SecureRandom().nextBytes(it) })
        out.write(("GET $path HTTP/1.1\r\nHost: $hostPort\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
        out.flush()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val c = input.read(); if (c < 0) throw java.io.IOException("connection closed during handshake")
            head.append(c.toChar()); if (head.length > 8192) throw java.io.IOException("handshake too long")
        }
        val status = head.lineSequence().first()
        if (!status.contains(" 101")) throw java.io.IOException("WebSocket refused: $status")
        val accept = head.lineSequence().firstOrNull { it.startsWith("Sec-WebSocket-Accept:", true) }?.substringAfter(':')?.trim()
        if (accept != null && accept != acceptKey(key)) throw java.io.IOException("bad Sec-WebSocket-Accept")
    }
}
