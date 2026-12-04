// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Tiny ADB client (protocol v1, 4 KB payloads, checksums on) ported from Mawaqit-Home so old adbd
 * versions such as Fire OS 6 accept it. Pure JVM (no Android APIs) so it is unit-tested against a fake adbd.
 * One stream at a time per connection (all public calls are synchronized).
 */
class MiniAdb private constructor(private val sock: Socket, private val log: (String) -> Unit) : Closeable {

    class Keys(val priv: PrivateKey, val pubAdb: ByteArray)
    class Msg(val cmd: Int, val a0: Int, val a1: Int, val data: ByteArray) {
        val name: String get() = when (cmd) {
            A_CNXN -> "CNXN"; A_AUTH -> "AUTH"; A_OKAY -> "OKAY"; A_WRTE -> "WRTE"
            A_CLSE -> "CLSE"; A_OPEN -> "OPEN"; A_STLS -> "STLS"; else -> Integer.toHexString(cmd)
        }
    }

    private val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
    private val out = BufferedOutputStream(sock.getOutputStream())
    private var nextLocal = 1
    var banner = ""
        private set
    var closed = false
        private set

    companion object {
        const val A_CNXN = 0x4e584e43; const val A_AUTH = 0x48545541; const val A_OPEN = 0x4e45504f
        const val A_OKAY = 0x59414b4f; const val A_WRTE = 0x45545257; const val A_CLSE = 0x45534c43
        const val A_STLS = 0x534c5453
        const val VERSION = 0x01000000; const val MAXDATA = 4096
        private val SHA1_PREFIX = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)

        fun loadKeys(dir: File, name: String = "device-agent"): Keys {
            val pf = File(dir, "adbkey2"); val qf = File(dir, "adbkey2.pub")
            if (!pf.exists() || !qf.exists()) {
                val g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048)
                val kp = g.generateKeyPair()
                pf.writeBytes(kp.private.encoded)
                qf.writeBytes(adbPublicKey(kp.public as RSAPublicKey, name))
            }
            val priv = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pf.readBytes()))
            return Keys(priv, qf.readBytes())
        }

        fun deleteKeys(dir: File) { File(dir, "adbkey2").delete(); File(dir, "adbkey2.pub").delete() }

        private fun le(v: BigInteger, len: Int): ByteArray {
            val be = v.toByteArray(); val r = ByteArray(len)
            for (i in 0 until minOf(len, be.size)) r[i] = be[be.size - 1 - i]
            return r
        }

        /** Android's RSAPublicKey struct (2048-bit): len, n0inv, modulus, rr, exponent; base64 + " name\0". */
        fun adbPublicKey(pub: RSAPublicKey, name: String): ByteArray {
            val n = pub.modulus
            val r32 = BigInteger.ONE.shiftLeft(32)
            val n0inv = n.mod(r32).modInverse(r32).negate().mod(r32).toLong()
            val rr = BigInteger.ONE.shiftLeft(2048).modPow(BigInteger.valueOf(2), n)
            val bb = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(64); bb.putInt(n0inv.toInt()); bb.put(le(n, 256)); bb.put(le(rr, 256)); bb.putInt(pub.publicExponent.toInt())
            return (Cmd.base64(bb.array()) + " " + name + "\u0000").toByteArray(Charsets.US_ASCII)
        }

        /** Connects and authenticates. The first time, the device shows "Allow USB debugging?" (we wait up to 40 s). */
        fun connect(host: String, port: Int, keys: Keys, log: (String) -> Unit = {}): MiniAdb {
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, port), 4000)
            s.soTimeout = 40_000
            val a = MiniAdb(s, log)
            try {
                a.send(A_CNXN, VERSION, MAXDATA, "host::\u0000".toByteArray())
                var sentSig = false; var sentKey = false
                while (true) {
                    val m = a.recv()
                    when (m.cmd) {
                        A_CNXN -> { a.banner = String(m.data).trim('\u0000', ' '); log("$host: connected (${a.banner.take(80)})"); s.soTimeout = 120_000; return a }
                        A_STLS -> throw Exception("device wants TLS (Android 11+ wireless-debugging port); use 'adb tcpip 5555'")
                        A_AUTH -> when {
                            !sentSig -> {
                                val sg = Signature.getInstance("NONEwithRSA")
                                sg.initSign(keys.priv); sg.update(SHA1_PREFIX + m.data)
                                a.send(A_AUTH, 2, 0, sg.sign()); sentSig = true
                            }
                            !sentKey -> { a.send(A_AUTH, 3, 0, keys.pubAdb); sentKey = true; log("$host: sent key, accept the prompt on the screen") }
                            else -> throw Exception("authorisation was refused")
                        }
                        else -> throw Exception("unexpected ${m.name}")
                    }
                }
            } catch (e: Exception) { a.close(); throw e }
        }
    }

    private val wlock = Any()

    private fun send(cmd: Int, a0: Int, a1: Int, data: ByteArray = ByteArray(0)) = synchronized(wlock) {
        var sum = 0
        for (b in data) sum += b.toInt() and 0xff
        val h = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        h.putInt(cmd).putInt(a0).putInt(a1).putInt(data.size).putInt(sum).putInt(cmd xor -1)
        out.write(h.array()); if (data.isNotEmpty()) out.write(data); out.flush()
    }

    private fun recv(): Msg {
        val hb = ByteArray(24)
        try { input.readFully(hb) } catch (e: Exception) { closed = true; throw e }
        val h = ByteBuffer.wrap(hb).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = h.int; val a0 = h.int; val a1 = h.int; val len = h.int
        if (len < 0 || len > 1 shl 20) { closed = true; throw Exception("bad length $len") }
        val d = ByteArray(len); if (len > 0) input.readFully(d)
        return Msg(cmd, a0, a1, d)
    }

    /**
     * Opens [service] (e.g. "shell:ls" or "exec:screencap -p"), optionally writes [stdinLen] bytes of [stdin]
     * with v1 flow control (wait for OKAY after each WRTE), and collects the output until the device closes.
     */
    /** Set once [stream] took over this connection (a reader thread then owns the socket). */
    @Volatile private var streaming: Stream? = null

    /**
     * A long-lived two-way stream, e.g. "exec:app_process ..." that reads commands line by line. The connection is
     * dedicated to it afterwards ([open] then throws). Output lines go to [onLine] on a reader thread.
     */
    inner class Stream internal constructor(private val local: Int, private val remote: Int, private val onLine: (String) -> Unit) : Closeable {
        private val acks = java.util.concurrent.Semaphore(0)
        private val pending = StringBuilder()
        @Volatile var alive = true
            private set

        internal fun readLoop() {
            try {
                while (alive) {
                    val m = recv()
                    if (m.a1 != local) continue
                    when (m.cmd) {
                        A_OKAY -> acks.release()
                        A_WRTE -> {
                            send(A_OKAY, local, remote)
                            pending.append(String(m.data, Charsets.UTF_8))
                            while (true) {
                                val i = pending.indexOf("\n"); if (i < 0) break
                                val l = pending.substring(0, i).trimEnd('\r'); pending.delete(0, i + 1)
                                runCatching { onLine(l) }
                            }
                        }
                        A_CLSE -> break
                    }
                }
            } catch (_: Exception) {
            } finally { alive = false; acks.release(); this@MiniAdb.close() }
        }

        /** Writes one line and waits for adbd's flow-control OKAY (a few ms on the LAN). */
        @Synchronized
        fun write(line: String) {
            if (!alive) throw java.io.IOException("stream closed")
            send(A_WRTE, local, remote, (line + "\n").toByteArray(Charsets.UTF_8))
            if (!acks.tryAcquire(5, java.util.concurrent.TimeUnit.SECONDS) || !alive) { close(); throw java.io.IOException("no answer from the device") }
        }

        override fun close() { alive = false; this@MiniAdb.close() }
    }

    @Synchronized
    fun stream(service: String, onLine: (String) -> Unit): Stream {
        check(streaming == null) { "stream already open" }
        val local = nextLocal++
        send(A_OPEN, local, 0, (service + "\u0000").toByteArray(Charsets.UTF_8))
        while (true) {
            val m = recv()
            if (m.a1 != local) continue
            when (m.cmd) {
                A_OKAY -> {
                    val st = Stream(local, m.a0, onLine)
                    streaming = st
                    sock.soTimeout = 0
                    Thread({ st.readLoop() }, "adb-stream").apply { isDaemon = true }.start()
                    return st
                }
                A_CLSE -> throw Exception("service refused: ${service.substringBefore(':')}")
            }
        }
    }

    @Synchronized
    fun open(service: String, stdin: InputStream? = null, stdinLen: Long = 0, maxOut: Int = 64 shl 20, progress: ((Long) -> Unit)? = null): ByteArray {
        check(streaming == null) { "connection is busy with a stream" }
        val local = nextLocal++
        send(A_OPEN, local, 0, (service + "\u0000").toByteArray(Charsets.UTF_8))
        val res = ByteArrayOutputStream()
        var remote = 0
        var done = false
        fun take(m: Msg): Boolean { // returns true for the OKAY we waited for
            if (m.a1 != local && m.cmd != A_CNXN) return false   // stale message of an older stream
            when (m.cmd) {
                A_OKAY -> { if (remote == 0) remote = m.a0; return true }
                A_WRTE -> {
                    if (res.size() + m.data.size > maxOut) throw Exception("output too large")
                    res.write(m.data); send(A_OKAY, local, m.a0)
                }
                A_CLSE -> done = true
            }
            return false
        }
        while (!done && remote == 0) take(recv())
        if (remote == 0) throw Exception("service refused: ${service.substringBefore(':')}")
        if (stdin != null && !done) {
            val buf = ByteArray(MAXDATA)
            var sent = 0L
            while (sent < stdinLen && !done) {
                val n = stdin.read(buf, 0, minOf(MAXDATA.toLong(), stdinLen - sent).toInt())
                if (n < 0) throw Exception("upload ended early at $sent of $stdinLen bytes")
                send(A_WRTE, local, remote, buf.copyOf(n))
                sent += n
                progress?.invoke(sent)
                while (!done && !take(recv())) { /* wait for OKAY, keep collecting output */ }
            }
        }
        while (!done) take(recv())
        return res.toByteArray()
    }

    /** Runs a shell command and returns (exitCode, output). */
    fun shell(cmd: String): Pair<Int, String> =
        Cmd.parseRc(String(open("shell:$cmd; echo __rc=$?"), Charsets.UTF_8))

    override fun close() { closed = true; runCatching { sock.close() } }
}
