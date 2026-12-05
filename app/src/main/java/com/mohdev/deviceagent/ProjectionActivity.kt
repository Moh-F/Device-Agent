// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import com.mohdev.deviceagent.core.ScreenStream

/** Invisible activity that only shows the system "start screen capture" dialog and hands the answer over. */
class ProjectionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            // Android 14+: ask for the ENTIRE screen. Without a config, some phones (Samsung One UI) offer only
            // "a single app", so the stream would show just one app instead of settings, home and all apps.
            val intent = if (Build.VERSION.SDK_INT >= 34) {
                runCatching { mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) }
                    .getOrElse { mpm.createScreenCaptureIntent() }
            } else mpm.createScreenCaptureIntent()
            startActivityForResult(intent, 1)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        ScreenStream.onConsent(resultCode, if (resultCode == RESULT_OK) data else null)
        finish()
    }
}
