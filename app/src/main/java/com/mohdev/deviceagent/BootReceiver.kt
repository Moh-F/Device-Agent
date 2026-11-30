// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.Settings

/** Starts the agent after a reboot (setting "autoStart"). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != "android.intent.action.QUICKBOOT_POWERON") return
        if (!Settings.bool("autoStart")) return
        AppLog.i("agent", "boot: starting")
        AgentService.sync(ctx)
    }
}
