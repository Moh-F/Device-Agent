// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast

/**
 * A message from the helper that appears on this device's screen, over any app ("I'm fixing the channel now").
 * Uses an overlay window when "display over other apps" is allowed (one-time setup grants it), else a toast.
 */
object Notice {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var shown: View? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    /** Returns how it was shown: "overlay" or "toast". */
    fun show(text: String, seconds: Int): String {
        val msg = text.trim().take(500)
        require(msg.isNotEmpty()) { "empty message" }
        val secs = seconds.coerceIn(3, 120)
        val canOverlay = Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(app)
        AppLog.i("notice", "message shown (${msg.length} chars, ${secs}s)")
        if (!canOverlay) {
            main.post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
            return "toast"
        }
        main.post { overlay(msg, secs) }
        return "overlay"
    }

    private fun overlay(msg: String, secs: Int) {
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        shown?.let { runCatching { wm.removeView(it) } }
        val d = app.resources.displayMetrics.density
        val v = TextView(app).apply {
            text = msg
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding((28 * d).toInt(), (20 * d).toInt(), (28 * d).toInt(), (20 * d).toInt())
            background = GradientDrawable().apply { setColor(0xEE0B1220.toInt()); cornerRadius = 18 * d; setStroke((2 * d).toInt(), 0xFF22D3EE.toInt()) }
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            setOnClickListener { hide() }
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (48 * d).toInt() }
        runCatching { wm.addView(v, lp); shown = v }
            .onFailure { AppLog.w("notice", "overlay failed: $it"); Toast.makeText(app, msg, Toast.LENGTH_LONG).show(); return }
        main.postDelayed({ if (shown === v) hide() }, secs * 1000L)
    }

    private var badgeView: TextView? = null

    /**
     * Small badge that stays in the top corner while the screen is watched ([text] = null removes it). Needs the
     * overlay grant; without it the agent's own notification is the only sign (Android also shows its cast icon).
     */
    fun badge(text: String?) {
        if (!::app.isInitialized) return
        main.post {
            val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            if (text == null) { badgeView?.let { runCatching { wm.removeView(it) } }; badgeView = null; return@post }
            badgeView?.let { it.text = text; return@post }
            if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(app)) return@post
            val d = app.resources.displayMetrics.density
            val v = TextView(app).apply {
                this.text = text
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                background = GradientDrawable().apply { setColor(0xDDB91C1C.toInt()); cornerRadius = 12 * d }
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            }
            @Suppress("DEPRECATION")
            val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.START; x = (16 * d).toInt(); y = (16 * d).toInt() }
            runCatching { wm.addView(v, lp); badgeView = v }.onFailure { AppLog.w("notice", "badge failed: $it") }
        }
    }

    private fun hide() {
        val v = shown ?: return
        shown = null
        runCatching { (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) }
    }

    /** Opens an app or the home screen without ADB (works on every device; background start needs the overlay grant). */
    fun open(pkg: String?): Boolean = runCatching {
        val i = if (pkg.isNullOrEmpty()) Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        else app.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: app.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrElse { AppLog.w("notice", "open $pkg failed: $it"); false }
}
