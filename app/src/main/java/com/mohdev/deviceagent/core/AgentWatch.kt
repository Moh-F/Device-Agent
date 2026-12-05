// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Watchdog inside the agent service: every 30 s it checks that the control server and the Tailscale gateway
 * are up and starts them again if they stopped (network change, crash of a worker thread). Nobody on the
 * device has to open the app. [restartSoon] restarts the server on request (quick action from the panel).
 */
object AgentWatch {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var running = false
    @Volatile var restarts = 0
        private set

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { check() }.onFailure { AppLog.w("watch", "check failed: $it") }
            main.postDelayed(this, 30_000)
        }
    }

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (running) return
        running = true
        main.postDelayed(tick, 30_000)
    }

    fun stop() { running = false; main.removeCallbacks(tick) }

    private fun check() {
        if (Settings.bool("lanServer") && !LanServer.running()) {
            restarts++
            AppLog.w("watch", "control server was down, starting it again")
            LanServer.start(app)
        }
        Gateway.sync()
        Support.sync()
        LanServer.refreshUrls()
    }

    fun restartSoon() {
        if (!::app.isInitialized) return
        main.postDelayed({
            AppLog.i("watch", "restart requested from the panel")
            LanServer.stop(); LanServer.start(app); Gateway.stop(); Gateway.sync()
        }, 1_000)
    }
}
