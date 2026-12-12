// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings as Sys
import android.view.KeyEvent
import android.view.View
import com.mohdev.deviceagent.ControlService
import org.json.JSONObject

/**
 * Remote input from the browser. Uses real key events over self-ADB when available (phones, Google TV with
 * network debugging); otherwise the accessibility service + AudioManager (Fire TV, where self-ADB is blocked).
 */
object Control {
    private lateinit var app: Context

    fun init(ctx: Context) { app = ctx.applicationContext; enableSelfIfPermitted() }

    val serviceOn: Boolean get() = ControlService.instance != null

    private fun component() = ComponentName(app, ControlService::class.java).flattenToString()

    fun canEnableSelf(): Boolean =
        app.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** With WRITE_SECURE_SETTINGS (granted once from a computer) the agent switches its own control service on. */
    @Volatile private var autoTried = false

    /**
     * [auto] = the periodic attempt of the main screen: only once per run. Some systems drop the service from the
     * list again (Google TV: "disallowed by device admin policy"), and repeating it every 5 s only floods the log.
     */
    fun enableSelfIfPermitted(auto: Boolean = false): Boolean {
        if (serviceOn || !canEnableSelf()) return serviceOn
        if (auto) { if (autoTried) return false; autoTried = true }
        return runCatching {
            val cr = app.contentResolver
            val cur = Sys.Secure.getString(cr, Sys.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val listed = cur.split(':').contains(component())
            val on = Sys.Secure.getInt(cr, Sys.Secure.ACCESSIBILITY_ENABLED, 0) == 1
            if (listed && on) return false   // already requested; the system did not start it (Fire OS): don't repeat every 5 s
            if (!listed) Sys.Secure.putString(cr, Sys.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (cur.isBlank()) component() else "$cur:${component()}")
            Sys.Secure.putString(cr, Sys.Secure.ACCESSIBILITY_ENABLED, "1")
            AppLog.i("control", "control service enabled by the agent")
            true
        }.onFailure { AppLog.e("control", "self-enable failed", it) }.getOrDefault(false)
    }

    /** Opens the system accessibility settings on the device (user switches "Device Agent" on). */
    fun openSettings() = runCatching {
        app.startActivity(Intent(Sys.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    private fun adbReady() = DeviceShell.state == DeviceShell.State.OK

    private fun audio() = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun media(code: Int): Boolean {
        val t = SystemClock.uptimeMillis()
        audio().dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio().dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
        return true
    }

    private fun volume(dir: Int): Boolean {
        audio().adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        return true
    }

    /** Key by name (KEYCODE_ prefix optional). Returns null when this key cannot be done without ADB. */
    private fun keyWithoutAdb(name: String): Boolean? {
        val s = ControlService.instance
        return when (name.removePrefix("KEYCODE_")) {
            "VOLUME_UP" -> volume(AudioManager.ADJUST_RAISE)
            "VOLUME_DOWN" -> volume(AudioManager.ADJUST_LOWER)
            "VOLUME_MUTE", "MUTE" -> volume(AudioManager.ADJUST_TOGGLE_MUTE)
            "MEDIA_PLAY_PAUSE" -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "MEDIA_PLAY" -> media(KeyEvent.KEYCODE_MEDIA_PLAY)
            "MEDIA_PAUSE" -> media(KeyEvent.KEYCODE_MEDIA_PAUSE)
            "MEDIA_NEXT" -> media(KeyEvent.KEYCODE_MEDIA_NEXT)
            "MEDIA_PREVIOUS" -> media(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "MEDIA_REWIND" -> media(KeyEvent.KEYCODE_MEDIA_REWIND)
            "MEDIA_FAST_FORWARD" -> media(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            "MEDIA_STOP" -> media(KeyEvent.KEYCODE_MEDIA_STOP)
            "DPAD_UP" -> s?.dpad(View.FOCUS_UP)
            "DPAD_DOWN" -> s?.dpad(View.FOCUS_DOWN)
            "DPAD_LEFT" -> s?.dpad(View.FOCUS_LEFT)
            "DPAD_RIGHT" -> s?.dpad(View.FOCUS_RIGHT)
            "DPAD_CENTER", "ENTER" -> s?.click()
            "BACK" -> s?.global(AccessibilityService.GLOBAL_ACTION_BACK)
            "HOME" -> s?.global(AccessibilityService.GLOBAL_ACTION_HOME)
            "APP_SWITCH" -> s?.global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            "NOTIFICATION" -> s?.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            "POWER" -> s?.global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            "DEL" -> s?.backspace()
            "SETTINGS" -> runCatching { app.startActivity(Intent(Sys.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            else -> null
        }
    }

    class Result(val ok: Boolean, val via: String, val msg: String = "")

    private fun noService() = Result(false, "none", "control service is off: enable 'Device Agent' in accessibility settings")

    /**
     * {"key":"DPAD_UP","long":false} | {"text":"..."} | {"tap":[x,y]} absolute px | {"tapN":[0..1,0..1]} relative to the screen |
     * {"swipeN":[x1,y1,x2,y2,ms]} relative | {"swipe":[x1,y1,x2,y2,ms]} absolute |
     * {"pathN":[[x,y],...],"ms":n} free-hand stroke (control service; ADB: straight swipe first -> last point) |
     * {"pinchN":[cx,cy,d0,d1,ms]} two fingers, distances relative to the screen width (control service only)
     */
    fun input(b: JSONObject): Result {
        val dm = app.resources.displayMetrics
        fun realW() = if (ScreenStream.realW > 0) ScreenStream.realW else dm.widthPixels
        fun realH() = if (ScreenStream.realH > 0) ScreenStream.realH else dm.heightPixels
        val shell: String? = when {
            b.has("key") -> Cmd.keyArg(b.optString("key"))?.let { (if (b.optBoolean("long")) "input keyevent --longpress " else "input keyevent ") + it }
            b.has("text") -> Cmd.inputText(b.optString("text"))
            b.has("tap") -> b.optJSONArray("tap")?.takeIf { it.length() == 2 }?.let { "input tap ${it.getInt(0)} ${it.getInt(1)}" }
            b.has("tapN") -> b.optJSONArray("tapN")?.takeIf { it.length() == 2 }?.let { "input tap ${(it.getDouble(0) * realW()).toInt()} ${(it.getDouble(1) * realH()).toInt()}" }
            b.has("swipeN") -> b.optJSONArray("swipeN")?.takeIf { it.length() == 5 }?.let { a ->
                "input swipe ${(a.getDouble(0) * realW()).toInt()} ${(a.getDouble(1) * realH()).toInt()} ${(a.getDouble(2) * realW()).toInt()} ${(a.getDouble(3) * realH()).toInt()} ${a.getInt(4)}"
            }
            b.has("swipe") -> b.optJSONArray("swipe")?.takeIf { it.length() == 5 }?.let { a -> "input swipe " + (0 until 5).joinToString(" ") { a.getInt(it).toString() } }
            else -> null
        }
        val s0 = ControlService.instance
        // gestures the shell "input" cannot do: free-hand path and two-finger pinch go through the control service first
        if (b.has("pathN") || b.has("pinchN")) {
            val pts = b.optJSONArray("pathN")?.let { a -> (0 until minOf(a.length(), 400)).mapNotNull { i -> a.optJSONArray(i)?.takeIf { it.length() == 2 }?.let { (it.getDouble(0).coerceIn(0.0, 1.0) * realW()).toFloat() to (it.getDouble(1).coerceIn(0.0, 1.0) * realH()).toFloat() } } }
            val ms = b.optLong("ms", 300)
            if (s0 != null) {
                if (pts != null) return Result(s0.path(pts, ms), "accessibility")
                val a = b.getJSONArray("pinchN")
                if (a.length() == 5) return Result(s0.pinch((a.getDouble(0) * realW()).toFloat(), (a.getDouble(1) * realH()).toFloat(),
                    (a.getDouble(2) * realW()).toFloat().coerceAtLeast(10f), (a.getDouble(3) * realW()).toFloat().coerceAtLeast(10f), a.getLong(4)), "accessibility")
            }
            if (pts != null && pts.size >= 2) return input(JSONObject().put("swipe", org.json.JSONArray(listOf(pts.first().first.toInt(), pts.first().second.toInt(), pts.last().first.toInt(), pts.last().second.toInt(), ms.coerceIn(80L, 3000L).toInt()))))
            return Result(false, "none", "two-finger gestures need the control service (accessibility) on this device")
        }
        // Arabic and other non-Latin text without the control service: through the clipboard + paste key over ADB
        if (b.has("text") && shell == null && s0 == null && adbReady()) {
            val t = b.optString("text").take(500)
            if (t.isNotEmpty()) return Tools.clipPut(t, true).let { Result(it.ok, "adb-clipboard", it.msg) }
        }
        if (adbReady() && shell != null) {
            if (DeviceShell.fastInput(shell)) return Result(true, "adb-fast")
            val r = runCatching { DeviceShell.shell(shell) }.getOrNull()
            if (r != null && r.first == 0) return Result(true, "adb")
        }
        val s = ControlService.instance
        // Fire OS 6: no accessibility, no self-ADB -> another agent in the home sends the input over network ADB
        if (s == null && shell != null && Relay.configured()) Relay.send(shell)?.let { return it }
        return when {
            b.has("key") -> keyWithoutAdb(b.optString("key").uppercase())?.let { Result(it, "accessibility") }
                ?: if (s == null) noService() else Result(false, "accessibility", "this key needs ADB on this device")
            b.has("text") -> s?.let { Result(it.type(b.optString("text").take(500)), "accessibility") } ?: noService()
            b.has("tap") -> s?.let { val a = b.getJSONArray("tap"); Result(it.tap(a.getDouble(0).toFloat(), a.getDouble(1).toFloat()), "accessibility") } ?: noService()
            b.has("tapN") -> s?.let { val a = b.getJSONArray("tapN"); Result(it.tap((a.getDouble(0) * realW()).toFloat(), (a.getDouble(1) * realH()).toFloat()), "accessibility") } ?: noService()
            b.has("swipeN") -> s?.let {
                val a = b.getJSONArray("swipeN")
                Result(it.swipe((a.getDouble(0) * realW()).toFloat(), (a.getDouble(1) * realH()).toFloat(), (a.getDouble(2) * realW()).toFloat(), (a.getDouble(3) * realH()).toFloat(), a.getLong(4)), "accessibility")
            } ?: noService()
            b.has("swipe") -> s?.let { val a = b.getJSONArray("swipe"); Result(it.swipe(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat(), a.getLong(4)), "accessibility") } ?: noService()
            else -> Result(false, "none", "bad input")
        }
    }
}
