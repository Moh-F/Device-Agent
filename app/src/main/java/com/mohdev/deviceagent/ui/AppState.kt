// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mohdev.deviceagent.core.UpdateInfo

object AppState {
    var update by mutableStateOf<UpdateInfo?>(null)
    var settingsOpen by mutableStateOf(false)
    var showLog by mutableStateOf(false)
    /** licence dialog: 0 = none, 1 = state and actions, 2 = activation code, 3 = licence key (LicenseUi.kt) */
    var lic by mutableStateOf(0)
    /** PIN pad request (ui/LockUi.kt): unlock before a protected step, or set a new PIN. */
    var pinAsk by mutableStateOf<PinAsk?>(null)
}
