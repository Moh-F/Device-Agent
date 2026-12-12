// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import org.json.JSONObject

/**
 * One-time setup so that the agent runs hands-free afterwards (a device whose owner cannot press anything):
 * - PROJECT_MEDIA allow: the system grants screen capture without the "Start now" dialog (also after updates/reboots)
 * - SYSTEM_ALERT_WINDOW allow: the agent may open that (invisible) consent step from the background
 * - WRITE_SECURE_SETTINGS: the agent switches its own control service on
 * - ACCESS_RESTRICTED_SETTINGS allow (Android 13+): lifts "restricted setting" for a sideloaded accessibility service
 * - battery / background exemptions so the service is not stopped
 *
 * These need ADB once: either the agent's own ADB (when the device allows it; accept "Allow debugging?" once) or a
 * computer (scripts/provision-device.ps1). Fire OS blocks self-ADB, so there the computer or a relay does it.
 */
object Provision {
    private lateinit var app: Context

    fun init(ctx: Context) { app = ctx.applicationContext }

    private val pkg get() = app.packageName

    /** The ADB shell commands, in order. Pure strings, also printed for the computer script. */
    fun commands(pkg: String, sdk: Int): List<String> = buildList {
        add("appops set $pkg PROJECT_MEDIA allow")
        add("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        add("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
        add("appops set $pkg WRITE_SETTINGS allow")   // brightness / rotation from the control page without ADB
        if (sdk >= 33) add("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        if (sdk >= 24) add("cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow")
        if (sdk >= 23) add("dumpsys deviceidle whitelist +$pkg")
    }

    private fun op(name: String): Int? = runCatching {
        val aom = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 29) aom.unsafeCheckOpNoThrow(name, Process.myUid(), pkg) else aom.checkOpNoThrow(name, Process.myUid(), pkg)
    }.getOrNull()

    /** Screen capture without a dialog (appop "android:project_media" = allowed). */
    fun mediaAuto(): Boolean = op("android:project_media") == AppOpsManager.MODE_ALLOWED

    fun overlay(): Boolean = Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(app)

    fun secureSettings(): Boolean = app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun done(): Boolean = mediaAuto() && overlay() && secureSettings()

    fun status(): JSONObject = JSONObject()
        .put("done", done()).put("screenWithoutDialog", mediaAuto()).put("backgroundStart", overlay())
        .put("secureSettings", secureSettings()).put("commands", org.json.JSONArray(commands(pkg, Build.VERSION.SDK_INT)))

    @Volatile var running = false
        private set

    /**
     * Runs the setup over the agent's own ADB. Not on Fire OS (self-ADB wedges adbd there). Blocking: call off the
     * main thread. Returns a short report; the first run may wait for "Allow debugging?" on the screen.
     */
    @Synchronized
    fun runSelf(): String {
        if (done()) return "ok"
        if (DeviceShell.amazon) return "Fire OS: run scripts/provision-device.ps1 from a computer once"
        running = true
        try {
            val out = StringBuilder()
            for (c in commands(pkg, Build.VERSION.SDK_INT)) {
                val r = runCatching { DeviceShell.shell(c) }
                val line = r.fold({ "${it.first} ${it.second.trim().take(120)}" }, { "x ${it.message}" })
                out.append(c.substringBefore(" $pkg")).append(": ").append(line).append('\n')
                if (r.isFailure) break
            }
            AppLog.i("setup", out.toString().trim())
            Control.enableSelfIfPermitted()
            return if (done()) "ok" else out.toString().trim()
        } finally { running = false }
    }

    /** Called when the service starts: does the setup once in the background if it is still missing. */
    fun autoRun() {
        if (done() || DeviceShell.amazon || running) return
        Thread({ runCatching { runSelf() }.onFailure { AppLog.w("setup", "auto setup failed: $it") } }, "setup").start()
    }
}
