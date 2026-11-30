// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.appname

import android.app.Application
import com.mohdev.appname.core.AppLog
import com.mohdev.appname.core.Settings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        Settings.init(this)
        Settings.syncFromSystem()
    }
}
