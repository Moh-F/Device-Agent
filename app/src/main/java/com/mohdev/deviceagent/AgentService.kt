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
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        val n = b.setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(getString(R.string.app_name))
            .setContentText(LanServer.address()).setContentIntent(open).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        // Android 10+: screen capture is only allowed from a foreground service of type mediaProjection
        ScreenStream.promote = {
            when {
                Build.VERSION.SDK_INT >= 34 -> startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                Build.VERSION.SDK_INT >= 29 -> startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Provision.autoRun()   // one-time hands-free setup (screen without dialog, control service) where self-ADB works
        Control.enableSelfIfPermitted(auto = true)
        return START_STICKY
    }

    override fun onDestroy() {
        ScreenStream.release()
        ScreenStream.promote = {}
        AgentWatch.stop()
        Support.stop(end = false)
        Gateway.stop()
        LanServer.stop()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "agent"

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
