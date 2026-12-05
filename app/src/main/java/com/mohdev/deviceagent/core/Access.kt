// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Who used the control page and when (in memory, last 200 entries): page opens, live view, and every change
 * (POST). Shown in the panel so the owner can see access to this device. Polling (GET /api/...) is not logged.
 */
object Access {
    class Entry(val time: Long, val ip: String, val what: String)

    private val list = ArrayDeque<Entry>()

    /** Which address range the client came from. */
    fun where(ip: ByteArray): String = when {
        Cmd.isTailscale(ip) -> "tailscale"
        ip.size == 4 && ip[0].toInt() == 127 -> "local"
        else -> "lan"
    }

    @Synchronized
    fun add(ip: String, what: String) {
        list.addLast(Entry(System.currentTimeMillis(), ip, what.take(80)))
        while (list.size > 200) list.removeFirst()
    }

    @Synchronized
    fun json(): JSONArray = JSONArray().also { a ->
        list.reversed().forEach { a.put(JSONObject().put("time", it.time).put("ip", it.ip).put("what", it.what)) }
    }
}
