// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Who used the control page and when (last 200 entries): page opens, live view, every change (POST) and every
 * security event (logins, wrong passwords / PINs, helpers). Shown in the panel so the owner can see access to this
 * device. Kept on disk ([init]) so it survives restarts and updates. Polling (GET /api/...) is not logged.
 */
object Access {
    class Entry(val time: Long, val ip: String, val what: String)

    private val list = ArrayDeque<Entry>()
    private var file: File? = null
    private var lines = 0

    /** Loads the saved log (app files dir). Without it the log stays in memory only (unit tests). */
    @Synchronized
    fun init(dir: File) {
        val f = File(dir, "access.log")
        file = f
        runCatching {
            if (!f.exists()) return
            val all = f.readLines()
            all.takeLast(200).forEach { l ->
                runCatching { JSONObject(l).let { list.addLast(Entry(it.getLong("time"), it.getString("ip"), it.getString("what"))) } }
            }
            lines = all.size
        }
    }

    /** A security event: also goes to the app log. */
    fun sec(ip: String, what: String) {
        add(ip, "🔒 $what")
        AppLog.i("security", what)
    }

    /** Which address range the client came from. */
    fun where(ip: ByteArray): String = when {
        Cmd.isTailscale(ip) -> "tailscale"
        ip.size == 4 && ip[0].toInt() == 127 -> "local"
        else -> "lan"
    }

    @Synchronized
    fun add(ip: String, what: String) {
        val e = Entry(System.currentTimeMillis(), ip, what.take(80))
        list.addLast(e)
        while (list.size > 200) list.removeFirst()
        val f = file ?: return
        runCatching {
            if (lines >= 400) {   // keep the file small: rewrite with the newest 200
                f.writeText(list.joinToString("") { line(it) })
                lines = list.size
            } else {
                f.appendText(line(e)); lines++
            }
        }
    }

    private fun line(e: Entry) = JSONObject().put("time", e.time).put("ip", e.ip).put("what", e.what).toString() + "\n"

    @Synchronized
    fun json(): JSONArray = JSONArray().also { a ->
        list.reversed().forEach { a.put(JSONObject().put("time", it.time).put("ip", it.ip).put("what", it.what)) }
    }
}
