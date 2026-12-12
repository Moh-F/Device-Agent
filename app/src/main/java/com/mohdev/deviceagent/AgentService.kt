// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.mohdev.deviceagent.core.AgentWatch
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.Control
import com.mohdev.deviceagent.core.Gateway
import com.mohdev.deviceagent.core.Provision
import com.mohdev.deviceagent.core.LanServer
import com.mohdev.deviceagent.core.ScreenStream
import com.mohdev.deviceagent.core.Settings
import com.mohdev.deviceagent.core.Share
import com.mohdev.deviceagent.core.ShareText
import com.mohdev.deviceagent.core.Support

/** Keeps the LAN control server alive while the agent's screen is not in front (foreground service). */
class AgentService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        LanServer.start(this)
        Gateway.sync()
        AgentWatch.start(this)
        Support.sync()   // "always available" remote help
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
        }
        val n = notification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        // Android 10+: screen capture is only allowed from a foreground service of type mediaProjection
        ScreenStream.promote = {
            val m = notification()
            when {
                Build.VERSION.SDK_INT >= 34 -> startForeground(1, m, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                Build.VERSION.SDK_INT >= 29 -> startForeground(1, m, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            }
        }
        // "stop all sharing" (core/Share.kt): the notification swaps its text and button
        Share.onChange = { runCatching { nm.notify(1, notification()) } }
    }

    /** Ongoing notification with a "Stop sharing" button (works without opening the app, also on the lock screen). */
    private fun notification(): Notification {
        val lang = Settings.lang()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        b.setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(getString(R.string.app_name)).setContentIntent(open).setOngoing(true)
        if (Share.isPaused()) {
            b.setContentText(ShareText.notifPaused.get(lang))
        } else {
            b.setContentText(LanServer.address())
            val stop = PendingIntent.getService(this, 1, Intent(this, AgentService::class.java).setAction(ACTION_STOP_SHARE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val end = PendingIntent.getService(this, 2, Intent(this, AgentService::class.java).setAction(ACTION_END_SESSION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            @Suppress("DEPRECATION")
            b.addAction(Notification.Action.Builder(0, ShareText.endShort.get(lang), end).build())
            @Suppress("DEPRECATION")
            b.addAction(Notification.Action.Builder(0, ShareText.stopShort.get(lang), stop).build())
        }
        return b.build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SHARE) { Share.stopAll("notification"); return START_STICKY }
        if (intent?.action == ACTION_END_SESSION) { Share.endSession("notification"); return START_STICKY }
        Provision.autoRun()   // one-time hands-free setup (screen without dialog, control service) where self-ADB works
        Control.enableSelfIfPermitted(auto = true)
        return START_STICKY
    }

    override fun onDestroy() {
        ScreenStream.release()
        ScreenStream.promote = {}
        Share.onChange = {}
        AgentWatch.stop()
        Support.stop(end = false)
        Gateway.stop()
        LanServer.stop()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "agent"
        private const val ACTION_STOP_SHARE = "com.mohdev.deviceagent.STOP_SHARE"
        private const val ACTION_END_SESSION = "com.mohdev.deviceagent.END_SESSION"

        /** Starts or stops the service to match the "lanServer" setting. */
        fun sync(ctx: Context) {
            val i = Intent(ctx, AgentService::class.java)
            if (Settings.bool("lanServer")) {
                runCatching { ContextCompat.startForegroundService(ctx, i) }.onFailure { AppLog.e("agent", "start failed", it) }
            } else {
                ctx.stopService(i)
            }
        }
    }
}
