// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.MiniAdb
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.concurrent.thread

/** Runs MiniAdb against a fake adbd that speaks protocol v1 with flow control. */
class MiniAdbTest {
    private class Fake(val authFirst: Boolean) {
        val server = ServerSocket(0)
        val port get() = server.localPort
        val services = mutableListOf<String>()
        var received = 0L
        var keySeen = false

        private fun send(o: OutputStream, cmd: Int, a0: Int, a1: Int, d: ByteArray = ByteArray(0)) {
            val h = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            h.putInt(cmd).putInt(a0).putInt(a1).putInt(d.size).putInt(d.sumOf { it.toInt() and 0xff }).putInt(cmd xor -1)
            o.write(h.array()); o.write(d); o.flush()
        }

        private fun recv(i: DataInputStream): Triple<Int, IntArray, ByteArray> {
            val hb = ByteArray(24); i.readFully(hb)
            val h = ByteBuffer.wrap(hb).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = h.int; val a0 = h.int; val a1 = h.int; val len = h.int
            val d = ByteArray(len); i.readFully(d)
            return Triple(cmd, intArrayOf(a0, a1), d)
        }

        fun run() = thread(isDaemon = true) {
            val s = server.accept()
            val i = DataInputStream(s.getInputStream()); val o = s.getOutputStream()
            check(recv(i).first == MiniAdb.A_CNXN)
            if (authFirst) {
                send(o, MiniAdb.A_AUTH, 1, 0, ByteArray(20) { it.toByte() })
                check(recv(i).first == MiniAdb.A_AUTH)                 // signature (unknown key)
                send(o, MiniAdb.A_AUTH, 1, 0, ByteArray(20) { it.toByte() })
                val k = recv(i); keySeen = k.second[0] == 3 && String(k.third).contains(" test")
            }
            send(o, MiniAdb.A_CNXN, 0x01000000, 4096, "device::fake\u0000".toByteArray())
            var remote = 100
            while (true) {
                val m = runCatching { recv(i) }.getOrNull() ?: break
                if (m.first != MiniAdb.A_OPEN) continue
                val local = m.second[0]
                val svc = String(m.third).trimEnd('\u0000'); services += svc
                val me = remote++
                send(o, MiniAdb.A_OKAY, me, local)
                fun write(d: ByteArray) { send(o, MiniAdb.A_WRTE, me, local, d); check(recv(i).first == MiniAdb.A_OKAY) }
                when {
                    svc.startsWith("exec:cmd package install") -> {
                        val size = svc.substringAfterLast(' ').toLong()
                        while (received < size) {
                            val w = recv(i); check(w.first == MiniAdb.A_WRTE)
                            received += w.third.size
                            send(o, MiniAdb.A_OKAY, me, local)
                        }
                        write("Success\n".toByteArray())
                    }
                    svc.startsWith("exec:screencap") -> { val png = ByteArray(10_000) { (it % 251).toByte() }; png.toList().chunked(4096).forEach { write(it.toByteArray()) } }
                    svc.startsWith("shell:") -> write("hello\r\n__rc=0\r\n".toByteArray())
                    else -> {}
                }
                send(o, MiniAdb.A_CLSE, me, local)
            }
        }
    }

    private fun keys(): MiniAdb.Keys {
        val dir = Files.createTempDirectory("adbk").toFile()
        val g = java.security.KeyPairGenerator.getInstance("RSA"); g.initialize(2048)
        val kp = g.generateKeyPair()
        return MiniAdb.Keys(kp.private, MiniAdb.adbPublicKey(kp.public as java.security.interfaces.RSAPublicKey, "test")).also { dir.delete() }
    }

    @Test fun shellAndBinaryExecAndStreamingInstall() {
        val f = Fake(authFirst = false); f.run()
        MiniAdb.connect("127.0.0.1", f.port, keys()).use { a ->
            assertEquals("device::fake", a.banner)
            assertEquals(0 to "hello", a.shell("echo hello"))
            val png = a.open("exec:screencap -p")
            assertEquals(10_000, png.size)
            assertArrayEquals(ByteArray(10_000) { (it % 251).toByte() }, png)
            val apk = ByteArray(50_000) { it.toByte() }
            val out = String(a.open("exec:cmd package install -r -S ${apk.size}", ByteArrayInputStream(apk), apk.size.toLong()))
            assertEquals("Success\n", out)
            assertEquals(50_000L, f.received)
            assertEquals(0 to "hello", a.shell("echo again"))   // stream ids keep working afterwards
        }
        assertEquals(listOf("shell:echo hello; echo __rc=$?", "exec:screencap -p", "exec:cmd package install -r -S 50000", "shell:echo again; echo __rc=$?"), f.services)
    }

    @Test fun sendsPublicKeyWhenSignatureIsUnknown() {
        val f = Fake(authFirst = true); f.run()
        MiniAdb.connect("127.0.0.1", f.port, keys()).use { assertEquals(0 to "hello", it.shell("x")) }
        assertTrue(f.keySeen)
    }
}
