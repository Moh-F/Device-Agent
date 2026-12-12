// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * "Stop all sharing" (button on the home screen and in the notification): one tap ends every way in.
 * - live view + remote control: every open WebSocket / log stream is closed and screen capture is released
 * - remote help over the internet relay: the session ends (code and all helper links die), "always available" goes off
 * - browser sessions of the control page are signed out, the Tailscale gateway port closes
 * - while paused, the control server answers 423 to everything (home network, Tailscale, relay)
 * Paused survives a restart. Resuming happens only on the device itself (behind the app PIN).
 */
object Share {
    var paused by mutableStateOf(false); private set

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    /** Called after a change, so the notification shows the right text and button (set by AgentService). */
    @Volatile var onChange: () -> Unit = {}

    fun init(ctx: Context) {
        app = ctx.applicationContext
        paused = prefs().getBoolean("paused", false)
    }

    private fun prefs() = app.getSharedPreferences("share", Context.MODE_PRIVATE)

    fun isPaused(): Boolean = ::app.isInitialized && paused

    /** Someone is in a session right now (watching / controlling, or a helper let in over the relay). Compose state. */
    fun inSession(): Boolean = Security.watchCount > 0 || Support.helpers.isNotEmpty()

    /** Something is shared right now (someone watching, or remote help is on). */
    fun active(): Boolean = ScreenStream.viewerCount() > 0 || Support.state != Support.State.OFF || Security.watching()

    /** Ends all sharing now. Safe from any thread; [by] goes to the security log ("device", "notification"). */
    fun stopAll(by: String) {
        main.post {
            paused = true
            prefs().edit().putBoolean("paused", true).apply()
            if (Settings.bool("supportAlways")) Settings.set("supportAlways", "false")
            Support.stop(end = true)
            LanServer.dropClients()
            Gateway.stop()
            ScreenStream.release()
            Security.logoutAll(by, log = false)
            Notice.badge(null)
            Access.sec(by, "all sharing stopped (live view, control, remote help, browser sessions)")
            AppLog.i("share", "all sharing stopped by $by")
            runCatching { Toast.makeText(app, ShareText.stopped.get(Settings.lang()), Toast.LENGTH_LONG).show() }
            onChange()
        }
    }

    /**
     * Ends only the CURRENT session ("End this session"): whoever watches or controls right now is disconnected
     * (their page says so and stops reconnecting), and helpers let in over the relay lose their link. Nothing else
     * changes: the link, the password, "always available" and later requests keep working as before.
     */
    fun endSession(by: String) {
        main.post {
            val viewers = LanServer.endLive()
            val helpers = Support.helpers.toList()
            if (Support.state != Support.State.OFF) {
                if (Settings.bool("supportAlways")) helpers.forEach { Support.revoke(it) }   // stays reachable, new requests ask again
                else Support.stop(end = true)                                                 // one-off help: code and links end
            }
            Access.sec(by, "current session ended ($viewers viewer(s), ${helpers.size} helper(s))")
            AppLog.i("share", "current session ended by $by")
            runCatching { Toast.makeText(app, ShareText.ended.get(Settings.lang()), Toast.LENGTH_LONG).show() }
        }
    }

    /** Lets the control page work again (the caller asks for the PIN first). Remote help stays off until asked. */
    fun resume(by: String) {
        main.post {
            paused = false
            prefs().edit().putBoolean("paused", false).apply()
            Gateway.sync()
            Access.sec(by, "sharing resumed")
            AppLog.i("share", "sharing resumed by $by")
            onChange()
        }
    }
}

/** Texts of "stop all sharing" (app, notification, control page). */
object ShareText {
    val stop = Tri("⛔ إيقاف كل المشاركة (حتى الاستئناف)", "⛔ Stop all sharing (until resumed)", "⛔ Alle Freigaben beenden (bis fortgesetzt)")
    val stopShort = Tri("إيقاف المشاركة", "Stop sharing", "Freigabe beenden")
    val resume = Tri("استئناف المشاركة", "Resume sharing", "Freigabe fortsetzen")
    val paused = Tri("المشاركة متوقفة", "Sharing is stopped", "Freigabe ist beendet")
    val pausedHint = Tri("لا أحد يستطيع رؤية الشاشة أو التحكم بالجهاز، لا من البيت ولا من الخارج، حتى تضغط «استئناف المشاركة» هنا.",
        "Nobody can see the screen or control this device, at home or from outside, until you press \"Resume sharing\" here.",
        "Niemand kann den Bildschirm sehen oder das Gerät steuern, weder zu Hause noch von außen, bis Sie hier „Freigabe fortsetzen“ drücken.")
    val endSession = Tri("⏹ إنهاء الجلسة الحالية", "⏹ End this session", "⏹ Diese Sitzung beenden")
    val endShort = Tri("إنهاء الجلسة", "End session", "Sitzung beenden")
    val ended = Tri("تم إنهاء الجلسة الحالية ✓", "Current session ended ✓", "Aktuelle Sitzung beendet ✓")
    val stopped = Tri("تم إيقاف كل المشاركة ✓", "All sharing stopped ✓", "Alle Freigaben beendet ✓")
    val notifPaused = Tri("المشاركة متوقفة · افتح التطبيق للاستئناف", "Sharing stopped · open the app to resume", "Freigabe beendet · App öffnen zum Fortsetzen")
    val pageMsg = Tri("أوقف صاحب الجهاز المشاركة من الجهاز نفسه. تعود هذه الصفحة للعمل بعد أن يضغط «استئناف المشاركة» على الجهاز.",
        "The owner stopped sharing on the device itself. This page works again once they press \"Resume sharing\" on the device.",
        "Der Besitzer hat die Freigabe am Gerät beendet. Diese Seite funktioniert wieder, sobald dort „Freigabe fortsetzen“ gedrückt wird.")
}
