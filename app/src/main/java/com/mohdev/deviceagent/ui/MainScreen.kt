// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohdev.deviceagent.R
import com.mohdev.deviceagent.core.Control
import com.mohdev.deviceagent.core.DeviceShell
import com.mohdev.deviceagent.core.LanServer
import com.mohdev.deviceagent.core.LicText
import com.mohdev.deviceagent.core.License
import com.mohdev.deviceagent.core.Qr
import com.mohdev.deviceagent.core.Relay
import com.mohdev.deviceagent.core.ScreenStream
import com.mohdev.deviceagent.core.Security
import com.mohdev.deviceagent.core.Settings
import com.mohdev.deviceagent.core.Share
import com.mohdev.deviceagent.core.ShareText
import com.mohdev.deviceagent.core.Support
import com.mohdev.deviceagent.core.adaptive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Agent home: connection card (QR + address, local and Tailscale) beside the status of the three
 * capabilities (live screen, control, ADB). Fits a 960x540 dp TV (1080p @ 320 dpi) and phones (stacked).
 */
@Composable
fun MainScreen() {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = System.currentTimeMillis()
            LanServer.refreshUrls()
            Control.enableSelfIfPermitted(auto = true)
            License.allowed()   // re-reads the stored answer against the clock (trial / licence running out)
            tick++
        }
    }
    // Probe self-ADB once while the user is in front of the screen (accept "Allow debugging?" if it appears).
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { DeviceShell.shell("echo ok") } } }

    val bg1 = Settings.color("bgColor")
    val brush: Brush = if (Settings.bool("bgGradient")) Brush.linearGradient(listOf(bg1, Settings.color("bg2Color"))) else SolidColor(bg1)
    val shift = if (Settings.bool("burnIn")) (((now / 60_000) % 5).toInt() - 2) * 2 else 0
    val lang = Settings.lang()
    val a = adaptive()
    val fg = Settings.color("textColor")
    val muted = Settings.color("mutedColor")
    val acc = Settings.color("accentColor")
    val useRemote = remember { mutableStateOf(false) }
    val local = LanServer.url
    val remote = LanServer.remoteUrl
    if (remote.isEmpty()) useRemote.value = false
    val shown = if (useRemote.value) remote else local
    val ctx = LocalContext.current
    var linkMsg by remember { mutableStateOf("") }
    LaunchedEffect(linkMsg) { if (linkMsg.isNotEmpty()) { delay(4_000); linkMsg = "" } }
    val controlOn = remember(tick) { Control.serviceOn }   // not Compose state: re-read every 5 s
    val relayOn = remember(tick) { Relay.configured() }

    BoxWithConstraints(Modifier.fillMaxSize().background(brush)) {
        val wide = maxWidth > maxHeight
        val pad = if (wide) 40.dp else 20.dp
        val qrSize: Dp = if (wide) minOf(maxHeight * 0.58f, 300.dp) else minOf(maxWidth * 0.7f, 300.dp)

        val info: @Composable () -> Unit = {
            Column(
                Modifier.widthIn(max = 520.dp),
                horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.ic_background)).border(1.dp, acc.copy(alpha = 0.4f), RoundedCornerShape(14.dp))) {
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(stringResource(R.string.app_name), color = fg, fontSize = a.text(Settings.int("titleSize").toFloat().let { if (wide) it else minOf(it, 32f) }),
                        fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = a.text(Settings.int("titleSize").toFloat().let { if (wide) it else minOf(it, 32f) }) * 1.15f)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    if (local.isNotEmpty()) Names.openFrom.get(lang) else Names.agentOff.get(lang),
                    color = muted, fontSize = 16.sp, textAlign = if (wide) TextAlign.Start else TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                StatusRow(Names.liveScreen.get(lang), when (ScreenStream.state) {
                    ScreenStream.State.STREAMING -> Names.stStreaming
                    ScreenStream.State.READY -> Names.stReady
                    ScreenStream.State.WAITING_CONSENT -> Names.stConsent
                    ScreenStream.State.OFF -> Names.stOnDemand
                }.get(lang), ScreenStream.state != ScreenStream.State.OFF, acc, fg, muted)
                StatusRow(Names.remoteControl.get(lang), (if (controlOn) Names.stOn else if (relayOn) Names.stRelay else Names.stOff).get(lang), controlOn || relayOn, acc, fg, muted)
                StatusRow("ADB", DeviceShell.state.name.lowercase(), DeviceShell.state == DeviceShell.State.OK, acc, fg, muted)
                StatusRow("Tailscale", if (remote.isNotEmpty()) Names.stOn.get(lang) else Names.stNotFound.get(lang), remote.isNotEmpty(), acc, fg, muted)
                // licence of this device (core/License.kt): shown once the system is on in the dashboard
                val licOk = !License.enabled || License.state.allowed
                if (License.enabled && License.state.st != "off") StatusRow(LicText.title.get(lang), LicText.state(lang), licOk && !License.state.warn, acc, fg, muted)
                if (!licOk) Text(LicText.needed.get(lang), color = Color(0xFFF59E0B), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(16.dp))
                val first = remember { FocusRequester() }
                // also after stop / resume: the pressed button is gone, the remote must not lose focus
                LaunchedEffect(Share.paused) { delay(150); runCatching { first.requestFocus() } }
                // "stop all sharing" (core/Share.kt): while stopped only "Resume" is offered (behind the app PIN)
                if (Share.paused) {
                    Text(ShareText.paused.get(lang), color = StopRed, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(ShareText.pausedHint.get(lang), color = muted, fontSize = 14.sp, textAlign = if (wide) TextAlign.Start else TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                    AgentButton(ShareText.resume.get(lang), acc, Modifier.focusRequester(first)) { guarded { Share.resume("device") } }
                } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!licOk) AgentButton("🔑 " + LicText.title.get(lang), acc, Modifier.focusRequester(first)) { AppState.lic = 1 }
                    if (!controlOn && !relayOn) {
                        AgentButton(Names.enableControl.get(lang), acc, if (licOk) Modifier.focusRequester(first) else Modifier) { if (!Control.enableSelfIfPermitted()) Control.openSettings() }
                    }
                    if (ScreenStream.state == ScreenStream.State.OFF) {
                        AgentButton(Names.allowScreen.get(lang), acc, if (controlOn && licOk) Modifier.focusRequester(first) else Modifier) { ScreenStream.requestConsent() }
                    }
                    if (Support.state == Support.State.OFF) {
                        AgentButton(HelpNames.ask.get(lang), acc) { Support.start() }
                    }
                    if (remote.isNotEmpty()) {
                        AgentButton(if (useRemote.value) Names.showLocal.get(lang) else Names.showRemote.get(lang), acc,
                            if (controlOn && licOk && ScreenStream.state != ScreenStream.State.OFF) Modifier.focusRequester(first) else Modifier) { useRemote.value = !useRemote.value }
                    }
                }
                if (!Share.paused) {
                    // "End this session": only whoever is connected now; "Stop all sharing" stays as the stronger option
                    if (Share.inSession()) {
                        Spacer(Modifier.height(10.dp))
                        EndButton(ShareText.endSession.get(lang)) { Share.endSession("device") }
                    }
                    Spacer(Modifier.height(10.dp))
                    StopButton(ShareText.stop.get(lang)) { Share.stopAll("device") }
                }
                Spacer(Modifier.height(10.dp))
                Text(Names.hint.get(lang), color = muted.copy(alpha = 0.8f), fontSize = 13.sp)
            }
        }

        val card: @Composable () -> Unit = {
            // app PIN set and locked: the link (token) is not shown to whoever holds the remote
            if (Share.paused) Column(Modifier.widthIn(max = qrSize + 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(qrSize * 0.6f).clip(RoundedCornerShape(16.dp)).background(StopRed.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Text("⛔", fontSize = 64.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text(ShareText.paused.get(lang), color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            } else if (Security.locked() && shown.isNotEmpty()) Column(Modifier.widthIn(max = qrSize + 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(qrSize * 0.6f).clip(RoundedCornerShape(16.dp)).background(fg.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                    Text("🔒", fontSize = 64.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text(LockNames.hidden.get(lang), color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                SmallButton(LockNames.show.get(lang), acc) { guarded {} }
            } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val qr = remember(shown) { if (shown.isEmpty()) null else Qr.bitmap(shown)?.asImageBitmap() }
                Box(Modifier.size(qrSize).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp), contentAlignment = Alignment.Center) {
                    if (qr != null) Image(qr, contentDescription = shown, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize().aspectRatio(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(if (useRemote.value) Names.fromAnywhere.get(lang) else Names.fromHome.get(lang), color = acc, fontSize = 14.sp)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    // tap the address = open the control page in this device's browser
                    Text(shown, color = fg, fontSize = 13.sp, textAlign = TextAlign.Center, textDecoration = TextDecoration.Underline,
                        modifier = Modifier.widthIn(max = qrSize + 80.dp).padding(top = 4.dp).tapOnly(enabled = shown.isNotEmpty()) { linkMsg = openLink(ctx, shown, lang) })
                }
                if (shown.isNotEmpty()) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SmallButton(Names.openLink.get(lang), acc) { linkMsg = openLink(ctx, shown, lang) }
                        SmallButton(Names.copyLink.get(lang), acc) { linkMsg = copyLink(ctx, shown, lang) }
                    }
                }
                if (linkMsg.isNotEmpty()) Text(linkMsg, color = muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }

        // while remote help is on, its code replaces the home-network QR
        val side: @Composable () -> Unit = { if (Support.state != Support.State.OFF) HelpCard(qrSize, acc, fg, muted) else card() }

        if (wide) {
            Row(
                Modifier.fillMaxSize().offset(shift.dp, shift.dp).padding(start = pad, end = pad, top = 56.dp, bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) { Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) { info() }; side() }
        } else {
            Column(
                // top padding 64 dp: room for the settings button above the title (no overlap)
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = pad, end = pad, top = 64.dp, bottom = pad),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) { info(); side() }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String, on: Boolean, acc: Color, fg: Color, muted: Color) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(if (on) acc else muted.copy(alpha = 0.4f)))
        Spacer(Modifier.width(10.dp))
        Text("$label: ", color = fg, fontSize = 16.sp)
        Text(value, color = if (on) acc else muted, fontSize = 16.sp)
    }
}

@Composable
private fun AgentButton(text: String, acc: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier.focusRing(RoundedCornerShape(16.dp)),
        colors = ButtonDefaults.buttonColors(containerColor = acc, contentColor = Color(0xFF0B1220)),
        shape = RoundedCornerShape(12.dp),
    ) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

private val StopRed = Color(0xFFF87171)

/** Red outlined button: "Stop all sharing". No PIN: anyone at the device may stop sharing. */
@Composable
private fun StopButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.focusRing(RoundedCornerShape(16.dp)), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, StopRed), colors = ButtonDefaults.outlinedButtonColors(contentColor = StopRed)) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Filled red button: "End this session" (shown only while someone is connected). No PIN. */
@Composable
private fun EndButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.focusRing(RoundedCornerShape(16.dp)), shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StopRed, contentColor = Color(0xFF0B1220))) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallButton(text: String, acc: Color, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.focusRing(), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, acc.copy(alpha = 0.6f)),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) { Text(text, color = acc, fontSize = 13.sp) }
}

/** Opens the control page in a browser on this device. TVs often have none: then say so. */
private fun openLink(ctx: Context, url: String, lang: String): String = runCatching {
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); ""
}.getOrElse { Names.noBrowser.get(lang) }

private fun copyLink(ctx: Context, url: String, lang: String): String = runCatching {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Device Agent", url))
    Names.copied.get(lang)
}.getOrElse { it.message ?: "x" }
