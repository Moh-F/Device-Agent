// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.ScreenStream

/**
 * Remote input without ADB (Fire TV blocks self-ADB): global actions, taps/swipes as gestures,
 * D-pad emulated by moving the input focus, OK = click on the focused element, text = set text (any language).
 * It also confirms the screen-capture dialog when the agent itself just asked for it (remote start).
 */
class ControlService : AccessibilityService() {
    companion object {
        @Volatile var instance: ControlService? = null
            private set
    }

    override fun onServiceConnected() {
        instance = this
        AppLog.i("control", "accessibility control connected")
    }

    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (System.currentTimeMillis() - ScreenStream.consentRequestedAt > 20_000) return
        if (e.packageName?.toString() != "com.android.systemui") return
        val root = rootInActiveWindow ?: return
        // "Don't show again" (Android 7-9) then the positive button ("Start now")
        root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/remember").firstOrNull()?.let { if (!it.isChecked) it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        val ok = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()
        if (ok != null && ok.isEnabled) {
            ok.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            AppLog.i("control", "confirmed the screen-capture dialog")
        }
    }

    fun global(action: Int): Boolean = performGlobalAction(action)

    fun tap(x: Float, y: Float, durationMs: Long = 50): Boolean = swipe(x, y, x, y, durationMs)

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, durationMs.coerceIn(1, 3000))).build()
        return dispatchGesture(g, null, null)
    }

    /** A free-hand stroke through [pts] (screen px), e.g. a pattern or a curved drag. */
    fun path(pts: List<Pair<Float, Float>>, durationMs: Long): Boolean {
        if (pts.isEmpty()) return false
        val p = Path().apply { moveTo(pts[0].first, pts[0].second); for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, durationMs.coerceIn(1, 10_000))).build()
        return dispatchGesture(g, null, null)
    }

    /** Two fingers around ([cx], [cy]) moving from distance [r0] to [r1] (px): pinch to zoom in or out. */
    fun pinch(cx: Float, cy: Float, r0: Float, r1: Float, durationMs: Long): Boolean {
        val ms = durationMs.coerceIn(50, 3000)
        val a = Path().apply { moveTo(cx - r0, cy); lineTo(cx - r1, cy) }
        val b = Path().apply { moveTo(cx + r0, cy); lineTo(cx + r1, cy) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(a, 0, ms))
            .addStroke(GestureDescription.StrokeDescription(b, 0, ms)).build()
        return dispatchGesture(g, null, null)
    }

    /** Selected text of the focused field, or its whole text (for "copy from the device"). */
    fun focusedText(): String? {
        val f = focused() ?: return null
        val t = f.text?.toString() ?: return null
        val s = f.textSelectionStart; val e = f.textSelectionEnd
        return if (s in 0 until e && e <= t.length) t.substring(s, e) else t
    }

    /** Pastes the clipboard into the focused field. */
    fun paste(): Boolean = focused()?.takeIf { it.isEditable }?.performAction(AccessibilityNodeInfo.ACTION_PASTE) == true

    private fun focused(): AccessibilityNodeInfo? =
        rootInActiveWindow?.let { it.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: it.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY) }

    private fun firstFocusable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isFocusable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) firstFocusable(n.getChild(i))?.let { return it }
        return null
    }

    /** direction: View.FOCUS_UP / DOWN / LEFT / RIGHT. Falls back to scrolling the list when no next element. */
    fun dpad(direction: Int): Boolean {
        val f = focused()
        if (f == null) {
            val first = firstFocusable(rootInActiveWindow) ?: return false
            return first.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        val next = f.focusSearch(direction)
        if (next != null && next != f && next.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) return true
        var s: AccessibilityNodeInfo? = f
        val act = if (direction == View.FOCUS_UP || direction == View.FOCUS_LEFT) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        while (s != null) { if (s.isScrollable && s.performAction(act)) return true; s = s.parent }
        return false
    }

    /** OK / Enter: click the focused element (or its clickable parent), else tap its centre. */
    fun click(): Boolean {
        val f = focused() ?: return false
        var n: AccessibilityNodeInfo? = f
        while (n != null) { if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true; n = n.parent }
        val r = Rect(); f.getBoundsInScreen(r)
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    /** Appends [text] to the focused text field (works with Arabic, unlike "input text"). */
    fun type(text: String, replace: Boolean = false): Boolean {
        val f = focused()?.takeIf { it.isEditable } ?: return false
        val cur = if (replace) "" else (f.text?.toString() ?: "")
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, cur + text) }
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    fun backspace(): Boolean {
        val f = focused()?.takeIf { it.isEditable } ?: return false
        val cur = f.text?.toString() ?: return false
        if (cur.isEmpty()) return true
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, cur.dropLast(1)) }
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }
}
