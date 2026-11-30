// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.Settings

/** Starts the agent after a reboot and after an update of the app itself (setting "autoStart"). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val a = intent.action
        if (a != Intent.ACTION_BOOT_COMPLETED && a != "android.intent.action.QUICKBOOT_POWERON" && a != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Settings.bool("autoStart")) return
        AppLog.i("agent", "${if (a == Intent.ACTION_MY_PACKAGE_REPLACED) "updated" else "boot"}: starting")
        AgentService.sync(ctx)
    }
}
