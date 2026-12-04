// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import java.lang.reflect.Method

/**
 * Fast remote input. NOT run inside the app: started once over ADB as the shell user
 * (`CLASSPATH=<agent apk> app_process / com.mohdev.deviceagent.core.Injector`) and then fed one line per input on stdin.
 * Each key costs about a millisecond instead of starting a new `input` process (300-800 ms on a Fire TV stick).
 * Lines (see [Cmd.injectLine]): "k code long", "t x y", "s x1 y1 x2 y2 ms", "x base64text", "p" = ping.
 */
object Injector {
    private lateinit var im: Any
    private lateinit var inject: Method

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            runCatching { Looper.prepareMainLooper() }
            val (obj, m) = try {
                val c = Class.forName("android.hardware.input.InputManagerGlobal")   // Android 14+
                c.getMethod("getInstance").invoke(null) to c.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            } catch (_: Throwable) {
                val c = Class.forName("android.hardware.input.InputManager")
                c.getMethod("getInstance").invoke(null) to c.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            }
            im = obj!!; inject = m
        } catch (t: Throwable) {
            out("fail $t"); return
        }
        out("ready")
        val r = System.`in`.bufferedReader()
        while (true) {
            val line = r.readLine() ?: break
            runCatching { handle(line.trim()) }.onFailure { out("err ${line.take(20)}: $it") }
        }
    }

    private fun out(s: String) { println(s); System.out.flush() }

    private fun ev(e: InputEvent) { inject.invoke(im, e, 0) }   // 0 = async

    private fun handle(l: String) {
        val a = l.split(' ')
        when (a[0]) {
            "p" -> out("pong")
            "k" -> key(a[1].toInt(), a.getOrNull(2) == "1")
            "t" -> { val d = SystemClock.uptimeMillis(); touch(d, MotionEvent.ACTION_DOWN, a[1].toFloat(), a[2].toFloat()); touch(d, MotionEvent.ACTION_UP, a[1].toFloat(), a[2].toFloat()) }
            "s" -> swipe(a[1].toFloat(), a[2].toFloat(), a[3].toFloat(), a[4].toFloat(), a[5].toLong())
            "x" -> text(String(android.util.Base64.decode(a[1], android.util.Base64.DEFAULT), Charsets.UTF_8))
            else -> out("err unknown")
        }
    }

    private fun keyEv(down: Long, action: Int, code: Int, repeat: Int = 0, flags: Int = 0) =
        KeyEvent(down, SystemClock.uptimeMillis(), action, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD)

    private fun key(code: Int, long: Boolean) {
        val d = SystemClock.uptimeMillis()
        ev(keyEv(d, KeyEvent.ACTION_DOWN, code))
        if (long) { Thread.sleep(600); ev(keyEv(d, KeyEvent.ACTION_DOWN, code, 1, KeyEvent.FLAG_LONG_PRESS)) }
        ev(keyEv(d, KeyEvent.ACTION_UP, code))
    }

    private fun touch(down: Long, action: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        ev(e); e.recycle()
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) {
        val d = SystemClock.uptimeMillis()
        touch(d, MotionEvent.ACTION_DOWN, x1, y1)
        val steps = (ms / 16).coerceIn(1, 120).toInt()
        for (i in 1..steps) {
            Thread.sleep(ms / steps)
            val f = i.toFloat() / steps
            touch(d, MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f)
        }
        touch(d, MotionEvent.ACTION_UP, x2, y2)
    }

    private fun text(s: String) {
        val map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
        for (ch in s) {
            val evs = map.getEvents(charArrayOf(ch)) ?: continue   // characters without a key (e.g. Arabic) are skipped
            for (e in evs) ev(e)
        }
    }
}
