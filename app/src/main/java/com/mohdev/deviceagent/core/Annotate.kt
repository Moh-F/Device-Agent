// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import org.json.JSONArray

/**
 * Drawing on the device's screen from the control page ("press here", circles, arrows): one transparent full-screen
 * overlay that never takes touches. Each stroke fades out a few seconds after it was drawn; "clear" removes all.
 * The person in front of the device sees the guidance over any app. Needs the overlay grant.
 */
object Annotate {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var view: Board? = null
    private const val KEEP_MS = 6000L
    private const val FADE_MS = 1200L

    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun allowed() = ::app.isInitialized && (Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(app))

    private class Stroke(val owner: Long, val color: Int, val path: Path) { var last = System.currentTimeMillis(); var lx = 0f; var ly = 0f }

    /** [pts] = [[x,y],...] in 0..1; [start] begins a new stroke of [owner] in [color]. */
    fun draw(owner: Long, pts: JSONArray, color: String, start: Boolean) {
        if (!allowed()) return
        val c = runCatching { Color.parseColor(color) }.getOrDefault(0xFFF43F5E.toInt())
        val list = (0 until minOf(pts.length(), 200)).mapNotNull { i -> pts.optJSONArray(i)?.takeIf { it.length() == 2 }?.let { it.optDouble(0).coerceIn(0.0, 1.0) to it.optDouble(1).coerceIn(0.0, 1.0) } }
        if (list.isEmpty()) return
        main.post { add(owner, list, c, start) }
    }

    fun clear(owner: Long? = null) = main.post {
        val v = view ?: return@post
        if (owner == null) v.strokes.clear() else v.strokes.removeAll { it.owner == owner }
        v.invalidate(); if (v.strokes.isEmpty()) close()
    }

    private fun add(owner: Long, pts: List<Pair<Double, Double>>, color: Int, start: Boolean) {
        val v = view ?: open() ?: return
        val w = v.width.takeIf { it > 0 } ?: app.resources.displayMetrics.widthPixels
        val h = v.height.takeIf { it > 0 } ?: app.resources.displayMetrics.heightPixels
        var s = if (start) null else v.strokes.lastOrNull { it.owner == owner }
        if (s == null) {
            if (v.strokes.size > 60) v.strokes.removeAt(0)
            s = Stroke(owner, color, Path()); v.strokes += s
            s.path.moveTo((pts[0].first * w).toFloat(), (pts[0].second * h).toFloat())
            s.lx = (pts[0].first * w).toFloat(); s.ly = (pts[0].second * h).toFloat()
        }
        for ((x, y) in pts) { val px = (x * w).toFloat(); val py = (y * h).toFloat(); s.path.quadTo(s.lx, s.ly, (px + s.lx) / 2, (py + s.ly) / 2); s.lx = px; s.ly = py }
        s.path.lineTo(s.lx, s.ly)
        s.last = System.currentTimeMillis()
        v.invalidate()
        main.removeCallbacks(tick); main.post(tick)
    }

    // redraws while strokes fade, closes the overlay when nothing is left
    private val tick = object : Runnable {
        override fun run() {
            val v = view ?: return
            val now = System.currentTimeMillis()
            v.strokes.removeAll { now - it.last > KEEP_MS + FADE_MS }
            if (v.strokes.isEmpty()) { close(); return }
            v.invalidate()
            main.postDelayed(this, if (v.strokes.any { now - it.last > KEEP_MS }) 50 else 500)
        }
    }

    private fun open(): Board? {
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val v = Board(app)
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        // the whole real screen (status and navigation bar included), the same area the stream shows
        val m = android.util.DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        lp.width = m.widthPixels; lp.height = m.heightPixels
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        return runCatching { wm.addView(v, lp); view = v; v }.onFailure { AppLog.w("annotate", "overlay failed: $it") }.getOrNull()
    }

    private fun close() {
        val v = view ?: return
        view = null
        runCatching { (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) }
    }

    private class Board(ctx: Context) : View(ctx) {
        val strokes = ArrayList<Stroke>()
        private val d = ctx.resources.displayMetrics.density
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        override fun onDraw(c: Canvas) {
            val now = System.currentTimeMillis()
            for (s in strokes) {
                val age = now - s.last
                val alpha = if (age <= KEEP_MS) 255 else (255 * (1f - (age - KEEP_MS).toFloat() / FADE_MS)).toInt().coerceIn(0, 255)
                p.color = Color.BLACK; p.alpha = alpha / 2; p.strokeWidth = 9 * d; c.drawPath(s.path, p)
                p.color = s.color; p.alpha = alpha; p.strokeWidth = 6 * d; c.drawPath(s.path, p)
            }
        }
    }
}
