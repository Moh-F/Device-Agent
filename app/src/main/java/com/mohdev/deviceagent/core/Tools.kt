// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings as Sys
import com.mohdev.deviceagent.ControlService
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The quick tools of the control page: volume and brightness sliders, rotation, notifications, quick settings,
 * lock / wake, screenshot on the device, split screen, and the clipboard between the browser and the device.
 * Each one uses what this device allows: the system API first, then the control service, then self-ADB.
 */
object Tools {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())

    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun audio() = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private fun adb() = DeviceShell.state == DeviceShell.State.OK
    private fun canWriteSystem() = Build.VERSION.SDK_INT < 23 || Sys.System.canWrite(app)

    private fun <T> onMain(block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return runCatching(block).getOrNull()
        var r: T? = null
        val l = CountDownLatch(1)
        main.post { r = runCatching(block).onFailure { AppLog.w("tools", "$it") }.getOrNull(); l.countDown() }
        l.await(3, TimeUnit.SECONDS)
        return r
    }

    private fun sysInt(name: String, def: Int) = runCatching { Sys.System.getInt(app.contentResolver, name) }.getOrDefault(def)

    /** Writes a system setting directly (WRITE_SETTINGS app-op from the one-time setup) or over self-ADB. */
    private fun putSystem(name: String, v: Int): Boolean {
        if (canWriteSystem() && runCatching { Sys.System.putInt(app.contentResolver, name, v) }.getOrDefault(false)) return true
        if (adb()) return runCatching { DeviceShell.shell("settings put system $name $v").first == 0 }.getOrDefault(false)
        return false
    }

    fun state(): JSONObject {
        val a = audio()
        val s = ControlService.instance
        return JSONObject()
            .put("volume", JSONObject().put("cur", a.getStreamVolume(AudioManager.STREAM_MUSIC)).put("max", a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)))
            .put("brightness", JSONObject().put("cur", sysInt(Sys.System.SCREEN_BRIGHTNESS, -1))
                .put("auto", sysInt(Sys.System.SCREEN_BRIGHTNESS_MODE, 0) == Sys.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC))
            .put("rotation", JSONObject().put("auto", sysInt(Sys.System.ACCELEROMETER_ROTATION, 1) == 1).put("user", sysInt(Sys.System.USER_ROTATION, 0)))
            .put("can", JSONObject().put("system", canWriteSystem() || adb()).put("service", s != null).put("adb", adb()).put("sdk", Build.VERSION.SDK_INT))
    }

    class R(val ok: Boolean, val via: String, val msg: String = "")

    private fun global(action: Int, minSdk: Int = 24): Boolean? =
        if (Build.VERSION.SDK_INT >= minSdk) ControlService.instance?.global(action) else null

    private fun key(code: Int): Boolean = adb() && runCatching {
        DeviceShell.fastInput("input keyevent $code") || DeviceShell.shell("input keyevent $code").first == 0
    }.getOrDefault(false)

    fun action(b: JSONObject): R {
        val a = b.optString("action")
        AppLog.i("tools", a)
        return when (a) {
            "volume" -> {
                val am = audio()
                val v = b.optInt("value", -1).coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, AudioManager.FLAG_SHOW_UI); R(true, "audio")
            }
            "brightness" -> {
                val v = b.optInt("value", 128).coerceIn(1, 255)
                val ok = putSystem(Sys.System.SCREEN_BRIGHTNESS_MODE, Sys.System.SCREEN_BRIGHTNESS_MODE_MANUAL) && putSystem(Sys.System.SCREEN_BRIGHTNESS, v)
                if (ok) R(true, "settings") else needSystem()
            }
            "autoBrightness" -> if (putSystem(Sys.System.SCREEN_BRIGHTNESS_MODE, if (b.optBoolean("on")) 1 else 0)) R(true, "settings") else needSystem()
            "rotate" -> {
                val v = b.optString("value")
                val ok = if (v == "auto") putSystem(Sys.System.ACCELEROMETER_ROTATION, 1)
                else putSystem(Sys.System.ACCELEROMETER_ROTATION, 0) && putSystem(Sys.System.USER_ROTATION, (v.toIntOrNull() ?: 0).coerceIn(0, 3))
                if (ok) R(true, "settings") else needSystem()
            }
            "notifications" -> pick(global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS), "cmd statusbar expand-notifications")
            "quickSettings" -> pick(global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS), "cmd statusbar expand-settings")
            "collapse" -> pick(null, "cmd statusbar collapse")
            "splitScreen" -> pick(global(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN), null)
            "lock" -> pick(global(8 /* GLOBAL_ACTION_LOCK_SCREEN */, 28), "input keyevent 223")
            "screenshot" -> pick(global(9 /* GLOBAL_ACTION_TAKE_SCREENSHOT */, 28), "input keyevent 120")
            "wake" -> if (key(224)) R(true, "adb") else R(wakeLock(), "wakelock")
            "powerMenu" -> pick(global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG), "input keyevent --longpress 26")
            else -> R(false, "none", "unknown action")
        }
    }

    private fun needSystem() = R(false, "none", "needs the one-time setup (WRITE_SETTINGS) or ADB on this device")

    private fun pick(service: Boolean?, shell: String?): R {
        if (service == true) return R(true, "accessibility")
        if (shell != null && adb() && runCatching { DeviceShell.shell(shell).first == 0 }.getOrDefault(false)) return R(true, "adb")
        return R(false, "none", if (ControlService.instance == null && !adb()) "needs the control service or ADB" else "not supported on this device")
    }

    @Suppress("DEPRECATION")
    private fun wakeLock(): Boolean = runCatching {
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "deviceagent:wake").acquire(3000)
        true
    }.getOrDefault(false)

    // ---------------------------------------------------------------- clipboard

    private fun cm() = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    fun clipSet(text: String): Boolean = onMain { cm().setPrimaryClip(ClipData.newPlainText("Device Agent", text)); true } == true

    /**
     * The device clipboard for the browser. Android 10+ hides the clipboard from apps in the background, so the
     * fallback is the selected (or whole) text of the focused field, which the control service can read.
     */
    fun clipGet(): JSONObject {
        val c = onMain { cm().primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString() }
        if (!c.isNullOrEmpty()) return JSONObject().put("ok", true).put("text", c.take(100_000)).put("from", "clipboard")
        val f = ControlService.instance?.focusedText()
        if (!f.isNullOrEmpty()) return JSONObject().put("ok", true).put("text", f.take(100_000)).put("from", "field")
        return JSONObject().put("ok", false).put("error", if (Build.VERSION.SDK_INT >= 29) "Android hides the clipboard from background apps: select text in a field instead" else "clipboard is empty")
    }

    /** Puts [text] on the device clipboard and, with [paste], pastes it into the focused field. */
    fun clipPut(text: String, paste: Boolean): R {
        val t = text.take(100_000)
        if (!clipSet(t)) return R(false, "none", "clipboard not available")
        if (!paste) return R(true, "clipboard")
        if (ControlService.instance?.paste() == true) return R(true, "accessibility")
        if (key(279 /* KEYCODE_PASTE */)) return R(true, "adb")
        return R(true, "clipboard", "copied; long-press the field and choose Paste")
    }
}
