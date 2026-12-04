// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Keeps one [Injector] process running on a device (over network ADB) and feeds it input lines.
 * [connect] opens a fresh ADB connection; it is used for "pm path" once and then dedicated to the injector stream.
 * Pure JVM. When the injector cannot start, [send] returns false for a minute so the caller uses `input` instead.
 */
class FastInput(
    private val pkg: String,
    private val connect: () -> MiniAdb,
    private val log: (String) -> Unit = {},
) {
    private var stream: MiniAdb.Stream? = null
    @Volatile private var failedAt = 0L
    @Volatile var lastError = ""
        private set

    val active: Boolean get() = stream?.alive == true

    @Synchronized
    private fun start(): MiniAdb.Stream? {
        stream?.let { if (it.alive) return it }
        if (System.currentTimeMillis() - failedAt < 60_000) return null
        var c: MiniAdb? = null
        try {
            c = connect()
            val (rc, out) = c.shell("pm path $pkg")
            val path = out.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("package:") }?.removePrefix("package:")
            if (rc != 0 || path == null || !Regex("^/[A-Za-z0-9._/=+~-]+\\.apk$").matches(path)) throw Exception("agent app not found on the device ($out)")
            val ready = CountDownLatch(1)
            var first = ""
            val st = c.stream("exec:CLASSPATH=$path app_process / com.mohdev.deviceagent.core.Injector") { line ->
                if (ready.count > 0) { first = line; ready.countDown() } else if (line.startsWith("err") || line.startsWith("fail")) log("injector: $line")
            }
            if (!ready.await(8, TimeUnit.SECONDS) || first != "ready") { st.close(); throw Exception("injector did not start: ${first.ifEmpty { "timeout" }}") }
            stream = st
            lastError = ""
            log("fast input ready")
            return st
        } catch (e: Throwable) {
            c?.close()
            failedAt = System.currentTimeMillis()
            lastError = e.message ?: e.toString()
            log("fast input unavailable: $lastError")
            return null
        }
    }

    /** Sends one injector line. False = not available (caller falls back to the slow path). */
    fun send(line: String): Boolean {
        repeat(2) {
            val st = start() ?: return false
            try { st.write(line); return true } catch (e: Throwable) { synchronized(this) { if (stream === st) stream = null }; log("fast input dropped: $e") }
        }
        return false
    }

    @Synchronized
    fun close() { stream?.close(); stream = null }
}
