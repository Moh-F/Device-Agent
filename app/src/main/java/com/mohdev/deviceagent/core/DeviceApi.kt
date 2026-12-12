// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings as Sys
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import com.mohdev.deviceagent.BuildConfig
import com.mohdev.deviceagent.InstallReceiver
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

class Req(
    val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>,
    val body: ByteArray, val input: InputStream, val len: Long,
) {
    fun json(): JSONObject = runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrDefault(JSONObject())
}

class Resp(val code: Int, val type: String, val body: ByteArray, val extra: String = "") {
    companion object {
        private const val JSON = "application/json; charset=utf-8"
        fun json(o: Any, code: Int = 200) = Resp(code, JSON, o.toString().toByteArray())
        fun err(msg: String, code: Int = 400) = json(JSONObject().put("ok", false).put("error", msg), code)
        fun ok(extra: JSONObject = JSONObject()) = json(extra.put("ok", true))
        fun png(b: ByteArray) = Resp(200, "image/png", b)
    }
}

/** The device-control API behind the LAN server. Every handler runs on a LAN worker thread. */
object DeviceApi {
    /** Paths with a raw (non-JSON, possibly huge) request body that LanServer must not buffer. */
    const val INSTALL_PATH = "/api/install"
    const val MAX_APK = 2L shl 30   // 2 GB

    fun handle(ctx: Context, r: Req): Resp? = try {
        route(ctx, r)
    } catch (e: Exception) {
        AppLog.w("api", "${r.path}: $e")
        Resp.err(e.message ?: e.toString(), 500)
    }

    private fun route(ctx: Context, r: Req): Resp? {
        val get = r.method == "GET"
        val post = r.method == "POST"
        return when {
            get && r.path == "/api/info" -> Resp.json(info(ctx))
            get && r.path == "/api/apps" -> Resp.json(apps(ctx, r.query["system"] == "1"))
            get && r.path == "/api/app/icon" -> icon(ctx, r.query["pkg"])
            post && r.path == "/api/app" -> appAction(ctx, r.json())
            post && r.path == INSTALL_PATH -> install(ctx, r)
            get && r.path == "/api/android-settings" -> listSettings(ctx, r.query["ns"])
            post && r.path == "/api/android-settings" -> putSetting(ctx, r.json())
            post && r.path == "/api/input" -> input(r.json())
            get && r.path == "/api/screenshot" -> screenshot()
            post && r.path == "/api/power" -> power(r.json())
            post && r.path == "/api/shell" -> shell(r.json())
            post && r.path == "/api/adb" -> adb(r.json())
            post && r.path == "/api/control" -> controlAction(r.json())
            post && r.path == "/api/relay" -> relay(r.json())
            get && r.path == "/api/samsung" -> Resp.json(SamsungTv.info())
            post && r.path == "/api/samsung" -> samsung(r.json())
            post && r.path == "/api/message" -> r.json().let { b ->
                Resp.json(JSONObject().put("ok", true).put("via", Notice.show(b.optString("text"), b.optInt("seconds", 15))))
            }
            post && r.path == "/api/quick" -> quick(r.json())
            get && r.path == "/api/tools" -> Resp.json(Tools.state())
            post && r.path == "/api/tools" -> Tools.action(r.json()).let { Resp.json(JSONObject().put("ok", it.ok).put("via", it.via).put("error", it.msg), if (it.ok) 200 else 409) }
            get && r.path == "/api/clipboard" -> Resp.json(Tools.clipGet())
            post && r.path == "/api/clipboard" -> r.json().let { b -> Tools.clipPut(b.optString("text"), b.optBoolean("paste")).let { Resp.json(JSONObject().put("ok", it.ok).put("via", it.via).put("output", it.msg)) } }
            get && r.path == "/api/access" -> Resp.json(Access.json())
            get && r.path == "/api/setup" -> Resp.json(Provision.status())
            post && r.path == "/api/setup" -> Resp.json(JSONObject().put("result", Provision.runSelf()).put("status", Provision.status()))
            else -> null
        }
    }

    // ---------------------------------------------------------------- info

    fun platform(ctx: Context): String {
        val pm = ctx.packageManager
        if (pm.hasSystemFeature("amazon.hardware.fire_tv") || Build.MANUFACTURER.equals("Amazon", true) && Build.MODEL.startsWith("AFT")) return "firetv"
        val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        if (ui.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return "tv"
        return if (ctx.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"
    }

    private fun info(ctx: Context): JSONObject {
        val o = JSONObject()
        o.put("agent", JSONObject().put("version", BuildConfig.VERSION_NAME).put("build", BuildConfig.VERSION_CODE))
        o.put("platform", platform(ctx))
        o.put("manufacturer", Build.MANUFACTURER).put("brand", Build.BRAND).put("model", Build.MODEL).put("device", Build.DEVICE)
        o.put("android", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT).put("abi", Build.SUPPORTED_ABIS.joinToString())
        o.put("uptimeSec", SystemClock.elapsedRealtime() / 1000)
        val dm = DisplayMetrics()
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION") val display = wm.defaultDisplay
        display.getRealMetrics(dm)
        o.put("res", JSONObject().put("w", dm.widthPixels).put("h", dm.heightPixels).put("dpi", dm.densityDpi))
        val mi = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        o.put("ram", JSONObject().put("total", mi.totalMem).put("free", mi.availMem))
        val st = StatFs(Environment.getDataDirectory().path)
        o.put("storage", JSONObject().put("total", st.totalBytes).put("free", st.availableBytes))
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { b ->
            val lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lvl >= 0 && b.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)) {
                o.put("battery", JSONObject().put("percent", lvl * 100 / sc).put("plugged", b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0))
            }
        }
        o.put("adb", JSONObject().put("state", DeviceShell.state.name.lowercase()).put("error", DeviceShell.lastError))
        o.put("control", JSONObject().put("accessibility", Control.serviceOn).put("canSelfEnable", Control.canEnableSelf())
            .put("relay", Relay.configured()).put("relayError", Relay.lastError))
        o.put("screen", JSONObject().put("state", ScreenStream.state.name.lowercase()).put("viewers", ScreenStream.viewerCount()).put("error", ScreenStream.lastError))
        o.put("setup", JSONObject().put("done", Provision.done()).put("screenWithoutDialog", Provision.mediaAuto()))
        o.put("display", JSONObject().put("w", dm.widthPixels).put("h", dm.heightPixels))
        return o
    }

    // ---------------------------------------------------------------- apps

    @Suppress("DEPRECATION")
    private fun pkgInfo(pm: PackageManager, pkg: String): PackageInfo? = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()

    @Suppress("DEPRECATION")
    private fun apps(ctx: Context, withSystem: Boolean): JSONArray {
        val pm = ctx.packageManager
        val arr = JSONArray()
        val list = pm.getInstalledPackages(0)
        for (p in list.sortedBy { it.packageName }) {
            val ai = p.applicationInfo ?: continue
            val system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val launch = pm.getLeanbackLaunchIntentForPackage(p.packageName) ?: pm.getLaunchIntentForPackage(p.packageName)
            if (system && !withSystem && launch == null) continue
            arr.put(JSONObject()
                .put("pkg", p.packageName)
                .put("label", runCatching { ai.loadLabel(pm).toString() }.getOrDefault(p.packageName))
                .put("version", p.versionName ?: "")
                .put("code", if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong())
                .put("system", system)
                .put("enabled", ai.enabled)
                .put("launchable", launch != null)
                .put("updated", p.lastUpdateTime))
        }
        return arr
    }

    private fun icon(ctx: Context, pkg: String?): Resp {
        if (!Cmd.validPkg(pkg)) return Resp.err("bad package")
        val d = runCatching { ctx.packageManager.getApplicationIcon(pkg!!) }.getOrNull() ?: return Resp.err("not found", 404)
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, 96, 96); d.draw(c)
        val b = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.PNG, 100, b)
        return Resp.png(b.toByteArray())
    }

    private fun launchComponent(ctx: Context, pkg: String): String? {
        val pm = ctx.packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return null
        return i.component?.flattenToShortString()
    }

    private fun appAction(ctx: Context, b: JSONObject): Resp {
        val pkg = b.optString("pkg")
        if (!Cmd.validPkg(pkg)) return Resp.err("bad package")
        if (pkg == ctx.packageName && b.optString("action") in listOf("uninstall", "disable", "clear", "stop")) return Resp.err("refusing to act on the agent itself")
        val p = Cmd.q(pkg)
        val cmd = when (b.optString("action")) {
            "launch" -> {
                val comp = launchComponent(ctx, pkg) ?: return Resp.err("no launcher activity")
                "am start -n ${Cmd.q(comp)}"
            }
            "stop" -> "am force-stop $p"
            "clear" -> "pm clear $p"
            "enable" -> "pm enable $p"
            "disable" -> "pm disable-user --user 0 $p"
            "uninstall" -> {
                val system = pkgInfo(ctx.packageManager, pkg)?.applicationInfo?.let { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 } ?: false
                // system apps can only be removed for the current user (restorable with "cmd package install-existing")
                if (system) "pm uninstall --user 0 $p" else if (b.optBoolean("keepData")) "pm uninstall -k $p" else "pm uninstall $p"
            }
            "restore" -> "cmd package install-existing $p"
            else -> return Resp.err("unknown action")
        }
        val res = runCatching { DeviceShell.shell(cmd) }
        res.getOrNull()?.let { (rc, out) ->
            val ok = rc == 0 && !out.contains("Failure") && !out.startsWith("Error")
            return Resp.json(JSONObject().put("ok", ok).put("output", out), if (ok) 200 else 500)
        }
        // No self-ADB: fall back to what a normal app may do (the device shows a confirmation)
        val noAdb = "ADB unavailable: ${res.exceptionOrNull()?.message}"
        return when (b.optString("action")) {
            "launch" -> ctx.packageManager.let { pm ->
                val i = (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))!!
                runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .fold({ Resp.ok(JSONObject().put("via", "intent")) }, { Resp.err("$noAdb; intent: ${it.message}", 500) })
            }
            "uninstall" -> runCatching {
                @Suppress("DEPRECATION")
                ctx.startActivity(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.fold({ Resp.ok(JSONObject().put("via", "confirm-on-device")) }, { Resp.err("$noAdb; intent: ${it.message}", 500) })
            else -> Resp.err(noAdb, 503)
        }
    }

    // ------------------------------------------------------------- install

    private fun install(ctx: Context, r: Req): Resp {
        if (r.len <= 0 || r.len > MAX_APK) return Resp.err("send the APK as the raw request body with Content-Length")
        val viaAdb = runCatching { DeviceShell.available() }.getOrDefault(false)
        if (viaAdb) {
            val (ok, out) = DeviceShell.install(r.input, r.len)
            return Resp.json(JSONObject().put("ok", ok).put("via", "adb").put("output", out), if (ok) 200 else 500)
        }
        // Fallback: PackageInstaller session; the device asks the user to confirm on screen.
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(r.len)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("base.apk", 0, r.len).use { o ->
                val buf = ByteArray(64 * 1024); var left = r.len
                while (left > 0) {
                    val n = r.input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) throw Exception("upload ended early")
                    o.write(buf, 0, n); left -= n
                }
                s.fsync(o)
            }
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pin = PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallReceiver::class.java), flags or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(pin.intentSender)
        }
        return Resp.ok(JSONObject().put("via", "installer").put("output", "confirm the installation on the device screen"))
    }

    // ------------------------------------------------------------ settings

    private fun sysUri(ns: String): Uri = when (ns) {
        "system" -> Sys.System.CONTENT_URI
        "secure" -> Sys.Secure.CONTENT_URI
        else -> Sys.Global.CONTENT_URI
    }

    /** Without ADB the settings provider can still be read directly (Fire TV blocks self-ADB). */
    private fun readDirect(ctx: Context, ns: String, key: String? = null): Map<String, String> {
        val m = sortedMapOf<String, String>()
        ctx.contentResolver.query(sysUri(ns), arrayOf("name", "value"), key?.let { "name=?" }, key?.let { arrayOf(it) }, null)?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { m[it] = c.getString(1) ?: "null" }
        }
        return m
    }

    /** Needs, once from a computer: pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS (secure/global)
     *  and appops set <pkg> WRITE_SETTINGS allow (system). */
    private fun writeDirect(ctx: Context, ns: String, key: String, value: String): Boolean {
        val cr = ctx.contentResolver
        return when (ns) {
            "system" -> Sys.System.putString(cr, key, value)
            "secure" -> Sys.Secure.putString(cr, key, value)
            else -> Sys.Global.putString(cr, key, value)
        }
    }

    private fun listSettings(ctx: Context, ns: String?): Resp {
        if (!Cmd.validNs(ns)) return Resp.err("ns must be system, secure or global")
        val viaAdb = runCatching { DeviceShell.shell(Cmd.settingsList(ns!!)) }.getOrNull()
        val map = if (viaAdb != null && viaAdb.first == 0) Cmd.parseSettingsList(viaAdb.second) else readDirect(ctx, ns!!)
        val o = JSONObject(); map.forEach { (k, v) -> o.put(k, v) }
        return Resp.json(o)
    }

    private fun putSetting(ctx: Context, b: JSONObject): Resp {
        val ns = b.optString("ns"); val key = b.optString("key")
        if (!Cmd.validNs(ns) || !Cmd.validSettingKey(key)) return Resp.err("bad ns or key")
        val delete = b.isNull("value") || !b.has("value")
        val value = if (delete) "" else b.get("value").toString().take(2000)
        val adb = runCatching { DeviceShell.shell(if (delete) Cmd.settingsDelete(ns, key) else Cmd.settingsPut(ns, key, value)) }.getOrNull()
        if (adb != null) {
            val now = DeviceShell.shell(Cmd.settingsGet(ns, key)).second
            AppLog.i("api", "settings $ns $key -> rc=${adb.first}")
            return Resp.json(JSONObject().put("ok", adb.first == 0).put("output", adb.second).put("value", now), if (adb.first == 0) 200 else 500)
        }
        if (delete) return Resp.err("deleting a key needs ADB", 503)
        val r = runCatching { writeDirect(ctx, ns, key, value) }
        AppLog.i("api", "settings (direct) $ns $key -> ${r.getOrNull() ?: r.exceptionOrNull()}")
        return r.fold(
            { ok -> Resp.json(JSONObject().put("ok", ok).put("via", "direct").put("value", readDirect(ctx, ns, key)[key] ?: "null"), if (ok) 200 else 500) },
            { e -> Resp.json(JSONObject().put("ok", false).put("error", "${e.message} | no ADB: grant once from a computer: adb shell pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS ; adb shell appops set ${ctx.packageName} WRITE_SETTINGS allow"), 403) },
        )
    }

    // --------------------------------------------------------------- input

    private fun input(b: JSONObject): Resp {
        val r = Control.input(b)
        return Resp.json(JSONObject().put("ok", r.ok).put("via", r.via).put("error", r.msg), if (r.ok) 200 else 503)
    }

    private fun screenshot(): Resp {
        val png = DeviceShell.execBytes("screencap -p")
        if (png.size < 8 || png[1] != 'P'.code.toByte()) return Resp.err("screencap failed: " + String(png.copyOf(minOf(200, png.size))), 500)
        return Resp.png(png)
    }

    /** One-tap help actions that work without ADB where possible. */
    private fun quick(b: JSONObject): Resp {
        val ok = when (b.optString("action")) {
            "home" -> Notice.open(null)
            "open" -> {
                val pkg = b.optString("pkg")
                if (!Cmd.validPkg(pkg)) return Resp.err("bad package")
                Notice.open(pkg)
            }
            "restart-agent" -> { AgentWatch.restartSoon(); true }
            else -> return Resp.err("action: home, open or restart-agent")
        }
        AppLog.i("api", "quick ${b.optString("action")} ${b.optString("pkg")}")
        return Resp.json(JSONObject().put("ok", ok).put("output", if (ok) "" else "not installed or not allowed"), if (ok) 200 else 404)
    }

    private fun power(b: JSONObject): Resp {
        val cmd = when (b.optString("action")) {
            "sleep" -> "input keyevent 223"
            "wake" -> "input keyevent 224"
            "toggle" -> "input keyevent 26"
            "reboot" -> "reboot"
            else -> return Resp.err("action: sleep, wake, toggle or reboot")
        }
        AppLog.i("api", "power ${b.optString("action")}")
        val (rc, out) = DeviceShell.shell(cmd)
        return Resp.json(JSONObject().put("ok", rc == 0).put("output", out))
    }

    private fun shell(b: JSONObject): Resp {
        if (!Settings.bool("allowShell")) return Resp.err("free shell is off (agent setting)", 403)
        val cmd = b.optString("cmd").take(4000)
        if (cmd.isBlank()) return Resp.err("empty")
        AppLog.i("api", "shell: ${cmd.take(80)}")
        val (rc, out) = DeviceShell.shell(cmd)
        return Resp.json(JSONObject().put("ok", rc == 0).put("rc", rc).put("output", out.take(1 shl 20)))
    }

    private fun controlAction(b: JSONObject): Resp = when (b.optString("action")) {
        "enable" -> Resp.json(JSONObject().put("ok", Control.enableSelfIfPermitted() || Control.openSettings()).put("on", Control.serviceOn))
        "screen-consent" -> { ScreenStream.requestConsent(); Resp.ok() }
        "screen-stop" -> { ScreenStream.release(); Resp.ok() }
        else -> Resp.err("action: enable, screen-consent or screen-stop")
    }

    /** Relay side: run one of the agent's input commands on another device in the home over network ADB. */
    private fun relay(b: JSONObject): Resp {
        val target = b.optString("target")
        val cmd = if (b.optString("action") == "test") "echo ok" else b.optString("cmd")
        return runCatching { Relay.run(target, cmd) }.fold(
            { Resp.json(JSONObject().put("ok", it.first == 0).put("output", it.second.take(2000)), if (it.first == 0) 200 else 500) },
            { e ->
                val why = e.message ?: e.toString()
                val hint = if (why.contains("authoris", true) || why.contains("timed out", true)) " | accept 'Allow debugging?' on $target" else ""
                AppLog.w("relay", "to $target failed: $why")
                Resp.json(JSONObject().put("ok", false).put("error", why + hint), if (e is IllegalArgumentException) 400 else 502)
            },
        )
    }

    /** Samsung TV bridge: {"action":"key","key":"KEY_UP","hold":false} | text | apps | launch | wake | disconnect. */
    private fun samsung(b: JSONObject): Resp = runCatching {
        when (b.optString("action")) {
            "key" -> { SamsungTv.key(b.optString("key"), b.optBoolean("hold")); Resp.ok() }
            "text" -> { SamsungTv.text(b.optString("text")); Resp.ok() }
            "apps" -> Resp.ok(JSONObject().put("apps", SamsungTv.apps()))
            "launch" -> { SamsungTv.launch(b.optString("appId")); Resp.ok() }
            "wake" -> { SamsungTv.wake(); Resp.ok() }
            "disconnect" -> { SamsungTv.disconnect(); Resp.ok() }
            else -> Resp.err("action: key, text, apps, launch, wake or disconnect")
        }
    }.getOrElse { e -> Resp.err(e.message ?: e.toString(), if (e is IllegalArgumentException) 400 else 502) }

    private fun adb(b: JSONObject): Resp {
        when (b.optString("action")) {
            "test" -> {
                val r = runCatching { DeviceShell.shell("id; getprop ro.build.version.release") }
                return r.fold(
                    { Resp.ok(JSONObject().put("output", it.second).put("state", DeviceShell.state.name.lowercase())) },
                    { Resp.json(JSONObject().put("ok", false).put("state", DeviceShell.state.name.lowercase()).put("error", it.message), 503) },
                )
            }
            "reset-key" -> { DeviceShell.resetKey(); return Resp.ok() }
        }
        return Resp.err("action: test or reset-key")
    }
}
