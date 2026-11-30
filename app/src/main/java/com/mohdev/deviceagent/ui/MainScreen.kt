// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohdev.deviceagent.R
import com.mohdev.deviceagent.core.Settings
import com.mohdev.deviceagent.core.adaptive
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import com.mohdev.deviceagent.core.Qr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.mohdev.deviceagent.core.DeviceShell
import com.mohdev.deviceagent.core.LanServer

/** Placeholder home screen. Replace the body with the app's real UI; keep reading colors and sizes from Settings. */
@Composable
fun MainScreen() {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 10)
        }
    }
    var hint by remember { mutableStateOf(true) }
    // Probe self-ADB while the user is in front of the screen, so the "Allow debugging?" prompt can be accepted.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { DeviceShell.shell("echo ok") } } }
    LaunchedEffect(Unit) { delay(20_000); hint = false }

    val bg1 = Settings.color("bgColor")
    val brush: Brush = if (Settings.bool("bgGradient")) Brush.verticalGradient(listOf(bg1, Settings.color("bg2Color"))) else SolidColor(bg1)
    val shift = if (Settings.bool("burnIn")) (((now / 60_000) % 5).toInt() - 2) * 2 else 0
    val lang = Settings.lang()
    val a = adaptive()

    Box(Modifier.fillMaxSize().background(brush)) {
        Column(
            Modifier.fillMaxSize().offset(shift.dp, shift.dp).padding(Settings.int("screenPad").dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                stringResource(R.string.app_name),
                color = Settings.color("textColor"),
                fontSize = a.text(Settings.int("titleSize").toFloat()),
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = a.contentMaxWidth).fillMaxWidth(),
            )
            val muted = Settings.color("mutedColor")
            val url = LanServer.url
            Text(
                if (url.isNotEmpty()) Names.openFrom.get(lang) else Names.agentOff.get(lang),
                color = muted, fontSize = a.text(20f), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
            if (url.isNotEmpty()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        url, color = Settings.color("accentColor"), fontSize = a.text(24f), textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = a.contentMaxWidth).fillMaxWidth().padding(top = 8.dp),
                    )
                }
                val qr = remember(url) { Qr.bitmap(url)?.asImageBitmap() }
                if (qr != null) {
                    Image(
                        qr, contentDescription = url, filterQuality = FilterQuality.None,
                        modifier = Modifier.padding(top = 16.dp).size(200.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp),
                    )
                }
            }
            Text(
                "${Names.adbState.get(lang)}: ${DeviceShell.state.name}",
                color = muted, fontSize = 16.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            if (hint) {
                Text(
                    Names.hint.get(lang),
                    color = Settings.color("mutedColor"),
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                )
            }
        }
    }
}
