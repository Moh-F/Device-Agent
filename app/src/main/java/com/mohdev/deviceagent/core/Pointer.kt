// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * The pointer of each person controlling from a browser, drawn over this device's screen with their name
 * ("Moh · Chrome"), so the person in front of the device sees who is controlling and where. One small overlay
 * window per viewer (needs the "display over other apps" grant of the one-time setup; without it nothing shows).
 * The window never takes touches or focus. It hides itself after a few seconds without movement.
 */
object Pointer {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val views = HashMap<Long, Arrow>()
    private const val IDLE_MS = 4000L

    fun init(ctx: Context) { app = ctx.applicationContext }

    /** True when the arrow can be drawn over this device's screen; the page then hides its own (one arrow only). */
    fun available() = enabled()

    private fun enabled() = ::app.isInitialized && Settings.bool("showPointer") &&
        (Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(app))

    /** [x], [y] in 0..1 of the screen; [press] = button held / tap ripple. */
    fun move(id: Long, name: String, x: Double, y: Double, press: Boolean = false) {
        if (x.isNaN() || y.isNaN() || !enabled()) return
        val nx = x.coerceIn(0.0, 1.0); val ny = y.coerceIn(0.0, 1.0)
        main.post { place(id, name, nx, ny, press) }
    }

    /** A tap or the end of a swipe at [x], [y]: short ripple at that point. */
    fun click(id: Long, name: String, x: Double, y: Double) {
        move(id, name, x, y, true)
        main.postDelayed({ views[id]?.let { it.press = false; it.invalidate() } }, 300)
    }

    fun hide(id: Long) = main.post { remove(id) }

    fun hideAll() = main.post { views.keys.toList().forEach { remove(it) } }

    private fun wm() = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private fun screen(): Pair<Int, Int> {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") wm().defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    private fun place(id: Long, name: String, x: Double, y: Double, press: Boolean) {
        val (w, h) = screen()
        var v = views[id]
        if (v == null) {
            v = Arrow(app, colorFor(name))
            @Suppress("DEPRECATION")
            val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.START }
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            v.label = name
            val ok = runCatching { wm().addView(v, lp) }.onFailure { AppLog.w("pointer", "overlay failed: $it") }.isSuccess
            if (!ok) return
            views[id] = v
        }
        if (v.label != name) { v.label = name; v.color = colorFor(name); v.requestLayout() }
        v.press = press
        v.visibility = View.VISIBLE
        val lp = v.layoutParams as WindowManager.LayoutParams
        // the arrow tip is at (pad, pad) inside the view
        lp.x = (x * w).toInt() - v.pad
        lp.y = (y * h).toInt() - v.pad
        runCatching { wm().updateViewLayout(v, lp) }
        v.invalidate()
        v.lastMove = System.currentTimeMillis()
        main.removeCallbacks(v.idle)
        main.postDelayed(v.idle, IDLE_MS)
    }

    private fun remove(id: Long) {
        val v = views.remove(id) ?: return
        main.removeCallbacks(v.idle)
        runCatching { wm().removeView(v) }
    }

    /** Same colour for the same name, so two helpers are easy to tell apart. */
    fun colorFor(name: String): Int = PALETTE[(name.hashCode() and 0x7fffffff) % PALETTE.size]

    // bright, readable on dark and light screens; the same list is in panel.html (PCOL)
    private val PALETTE = intArrayOf(0xFF22D3EE.toInt(), 0xFFF472B6.toInt(), 0xFFFBBF24.toInt(), 0xFF34D399.toInt(), 0xFFA78BFA.toInt(), 0xFFFB923C.toInt())

    /** Sanitised name from the browser: one line, at most 32 characters. */
    fun cleanName(s: String?): String = (s ?: "").replace(Regex("[\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]"), "").trim().take(32)

    private class Arrow(ctx: Context, var color: Int) : View(ctx) {
        val d = ctx.resources.displayMetrics.density
        val pad = (10 * d).toInt()
        var label = ""
        var press = false
        var lastMove = 0L
        val idle = Runnable { visibility = GONE }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
        private val arrow = Path()
        private val size = 26 * d

        init {
            text.textSize = 14 * d
            arrow.moveTo(0f, 0f); arrow.lineTo(0f, size); arrow.lineTo(size * 0.28f, size * 0.74f)
            arrow.lineTo(size * 0.48f, size * 1.12f); arrow.lineTo(size * 0.64f, size * 1.04f)
            arrow.lineTo(size * 0.45f, size * 0.68f); arrow.lineTo(size * 0.78f, size * 0.68f); arrow.close()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val tw = if (label.isEmpty()) 0f else text.measureText(label) + 20 * d
            setMeasuredDimension((pad + size * 0.7f + tw + pad).toInt(), (pad + size * 1.2f + 28 * d + pad).toInt())
        }

        override fun onDraw(c: Canvas) {
            if (visibility != VISIBLE) return
            c.save(); c.translate(pad.toFloat(), pad.toFloat())
            if (press) { fill.color = (color and 0x00FFFFFF) or 0x66000000; c.drawCircle(0f, 0f, 18 * d, fill) }
            fill.color = color
            stroke.color = Color.BLACK; stroke.strokeWidth = 2.5f * d
            c.drawPath(arrow, fill); c.drawPath(arrow, stroke)
            if (label.isNotEmpty()) {
                val tw = text.measureText(label)
                val l = size * 0.62f; val t = size * 1.0f
                val r = RectF(l, t, l + tw + 20 * d, t + 26 * d)
                fill.color = color; c.drawRoundRect(r, 13 * d, 13 * d, fill)
                stroke.strokeWidth = 1.5f * d; c.drawRoundRect(r, 13 * d, 13 * d, stroke)
                text.color = 0xFF0B1220.toInt()
                c.drawText(label, l + 10 * d, t + 18.5f * d, text)
            }
            c.restore()
        }
    }
}
