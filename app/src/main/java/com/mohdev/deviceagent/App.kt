// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.app.Application
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.Control
import com.mohdev.deviceagent.core.DeviceShell
import com.mohdev.deviceagent.core.ScreenStream
import com.mohdev.deviceagent.core.Notice
import com.mohdev.deviceagent.core.Support
import com.mohdev.deviceagent.core.Provision
import com.mohdev.deviceagent.core.Relay
import com.mohdev.deviceagent.core.SamsungTv
import com.mohdev.deviceagent.core.Stats
import com.mohdev.deviceagent.core.Settings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        Settings.init(this)
        Settings.syncFromSystem()
        AppLog.onError = { Stats.reportSoon(this) }
        DeviceShell.init(this)
        ScreenStream.init(this)
        Control.init(this)
        Relay.init(this)
        SamsungTv.init(this)
        Provision.init(this)
        Notice.init(this)
        com.mohdev.deviceagent.core.Pointer.init(this)
        com.mohdev.deviceagent.core.Tools.init(this)
        com.mohdev.deviceagent.core.Annotate.init(this)
        com.mohdev.deviceagent.core.Access.init(filesDir)
        com.mohdev.deviceagent.core.Security.init(this)
        com.mohdev.deviceagent.core.Share.init(this)
        Support.init(this)
        runCatching { com.mohdev.deviceagent.core.License.init(this) }.onFailure { AppLog.e("init", "licence", it) }
    }
}
