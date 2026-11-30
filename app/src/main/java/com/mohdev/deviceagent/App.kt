// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.app.Application
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.DeviceShell
import com.mohdev.deviceagent.core.Settings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        Settings.init(this)
        Settings.syncFromSystem()
        DeviceShell.init(this)
    }
}
