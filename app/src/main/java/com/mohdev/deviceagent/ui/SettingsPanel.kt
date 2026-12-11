// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohdev.deviceagent.core.AppLog
import com.mohdev.deviceagent.core.FBool
import com.mohdev.deviceagent.core.FChoice
import com.mohdev.deviceagent.core.FColor
import com.mohdev.deviceagent.core.FInt
import com.mohdev.deviceagent.core.FText
import com.mohdev.deviceagent.core.Field
import com.mohdev.deviceagent.core.Gateway
import com.mohdev.deviceagent.core.LanServer
import com.mohdev.deviceagent.core.LicText
import com.mohdev.deviceagent.core.DeviceShell
import com.mohdev.deviceagent.core.Provision
import com.mohdev.deviceagent.core.Schema
import com.mohdev.deviceagent.core.Security
import com.mohdev.deviceagent.core.Support
import com.mohdev.deviceagent.core.Settings
import com.mohdev.deviceagent.core.Tri
import com.mohdev.deviceagent.core.Updater
import kotlinx.coroutines.launch

private sealed class Item {
    class Header(val text: String) : Item()
    class FieldItem(val f: Field) : Item()
    class Info(val text: String) : Item()
    class Action(val label: Tri, val run: () -> Unit) : Item()
    class Open(val icon: String, val title: String, val hint: String, val index: Int) : Item()
}

/** index of the licence tile: opens the licence dialog, not a section */
private const val LIC = 1000

// fully opaque: at 95 % the main screen showed through as a ghost (on the device and in the live view)
private val PanelBg = Color(0xFF0B1220)
private val Fg = Color(0xFFF1F5F2)
private val Mut = Color(0xFF94A3B8)
private val Acc = Color(0xFF22D3EE)

private val tools = Tri("الأدوات والصيانة", "Tools & maintenance", "Werkzeuge & Wartung")
private val toolsHint = Tri("التحديث، الإعداد التلقائي، السجل، ADB", "Updates, automatic setup, log, ADB", "Updates, Auto-Einrichtung, Protokoll, ADB")
private val gatewayOpen = Tri("افتح الجهاز الآخر من أي مكان (Tailscale):", "Open the other device from anywhere (Tailscale):", "Anderes Gerät von überall öffnen (Tailscale):")
private val back = Tri("رجوع", "Back", "Zurück")
private val setupRun = Tri("إعداد تلقائي لمرة واحدة (بث وتحكم دون لمس)", "One-time automatic setup (hands-free screen and control)", "Einmalige Auto-Einrichtung (Bild und Steuerung ohne Tippen)")
private val setupOk = Tri("الإعداد التلقائي مكتمل ✓", "Automatic setup complete ✓", "Auto-Einrichtung abgeschlossen ✓")
private val setupMissing = Tri("الإعداد التلقائي غير مكتمل: سيطلب الجهاز \"البدء الآن\" عند البث", "Automatic setup missing: the device asks \"Start now\" for the live view", "Auto-Einrichtung fehlt: das Gerät fragt beim Live-Bild \"Jetzt starten\"")

/**
 * Settings menu: first the main sections (big tiles), then the chosen section with its sub-headers.
 * Works with the remote (up/down = move, left/right = change, OK = toggle/open, Back = up one level) and by touch.
 */
@Composable
fun SettingsPanel(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val lang = Settings.lang()
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var status by remember { mutableStateOf("") }
    var section by remember { mutableStateOf(-1) }   // -1 = overview, 0..n-1 = Schema.sections, n = tools
    BackHandler(section >= 0) { section = -1; status = "" }
    LaunchedEffect(section) { runCatching { first.requestFocus() } }

    val n = Schema.sections.size
    val rows = buildList<Item> {
        when {
            section < 0 -> {
                Schema.sections.forEachIndexed { i, sec ->
                    add(Item.Open(sec.icon, sec.title.get(lang), sec.groups.joinToString(" · ") { it.get(lang) }, i))
                }
                add(Item.Open("🧰", tools.get(lang), toolsHint.get(lang), n))
                add(Item.Open("🔑", LicText.title.get(lang), LicText.state(lang), LIC))
                add(Item.Action(Names.close) { AppState.settingsOpen = false })
            }
            section < n -> {
                val sec = Schema.sections[section]
                add(Item.Action(back) { section = -1; status = "" })
                for (g in sec.groups) {
                    val fs = Schema.fields.filter { it.group == g }
                    if (fs.isEmpty()) continue
                    add(Item.Header(g.get(lang)))
                    securityRows(g, lang) { status = it }.forEach { add(it) }
                    for (f in fs) {
                        add(Item.FieldItem(f))
                        if (f.key == "lanServer" && LanServer.url.isNotEmpty()) add(Item.Info("${Names.lanOpen.get(lang)}\n${LanServer.url}"))
                        if (f.key == "gateway") Gateway.outsideUrl(LanServer.tailscaleIp()).takeIf { it.isNotEmpty() }?.let { add(Item.Info("${gatewayOpen.get(lang)}\n$it")) }
                    }
                }
            }
            else -> {
                add(Item.Action(back) { section = -1; status = "" })
                add(Item.Header(Names.update.get(lang)))
                add(Item.Action(Names.checkUpdate) {
                    scope.launch {
                        val u = Updater.check(ctx, ignoreSnooze = true)
                        if (u != null) AppState.update = u else status = Names.upToDate.get(lang)
                    }
                })
                add(Item.Header(Names.remoteControl.get(lang)))
                add(Item.Info((if (Provision.done()) setupOk else setupMissing).get(lang)))
                add(Item.Action(setupRun) {
                    status = Names.wait.get(lang)
                    scope.launch {
                        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Provision.runSelf() } }
                        status = r.fold({ if (it == "ok") setupOk.get(lang) else it }, { it.message ?: "x" })
                    }
                })
                add(Item.Action(Names.testAdb) {
                    status = Names.wait.get(lang)
                    scope.launch {
                        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { DeviceShell.shell("echo ok") } }
                        status = if (r.isSuccess) Names.adbOk.get(lang) else "${Names.adbFail.get(lang)}\n${r.exceptionOrNull()?.message ?: ""}"
                    }
                })
                add(Item.Action(Names.newToken) { LanServer.rotate(); status = Names.done.get(lang) })
                add(Item.Action(Names.resetAdbKey) { DeviceShell.resetKey(); status = Names.done.get(lang) })
                add(Item.Header(Names.viewLog.get(lang)))
                add(Item.Action(Names.viewLog) { AppState.showLog = true })
                add(Item.Action(Names.clearLog) { AppLog.clear(); status = Names.done.get(lang) })
                add(Item.Action(Names.reset) { Settings.resetAll(); status = Names.done.get(lang) })
                add(Item.Info(Names.privacy.get(lang)))
            }
        }
    }
    val title = when {
        section < 0 -> Names.settings.get(lang)
        section < n -> Schema.sections[section].title.get(lang)
        else -> tools.get(lang)
    }
    val firstIndex = rows.indexOfFirst { it is Item.Open || it is Item.Action || (it is Item.FieldItem && it.f !is FText) }

    Column(modifier.fillMaxHeight().background(PanelBg).padding(16.dp)) {
        Text(title, color = Fg, fontSize = 22.sp)
        if (status.isNotEmpty()) Text(status, color = Acc, fontSize = 14.sp)
        Spacer(Modifier.size(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(rows) { i, item ->
                val m = if (i == firstIndex) Modifier.focusRequester(first) else Modifier
                when (item) {
                    is Item.Header -> Text(item.text, color = Acc, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp))
                    is Item.Info -> Text(item.text, color = Mut, fontSize = 13.sp)
                    is Item.Action -> ActionRow(item.label.get(lang), m, item.run)
                    is Item.Open -> OpenRow(item, m) { if (item.index == LIC) AppState.lic = 1 else { section = item.index; status = "" } }
                    is Item.FieldItem -> FieldRow(item.f, lang, m)
                }
            }
        }
    }
}

/** PIN, password and helper actions shown under the headers of the security section. */
private fun securityRows(g: Tri, lang: String, say: (String) -> Unit): List<Item> = when (g) {
    Schema.gLock -> if (Security.pinSet) listOf(
        Item.Info(LockNames.pinOn.get(lang)),
        Item.Action(LockNames.changePin) { AppState.pinAsk = PinAsk(PinAsk.Mode.NEW) { say(Names.done.get(lang)) } },
        Item.Action(LockNames.removePin) { Security.clearPin("device"); say(Names.done.get(lang)) },
    ) else listOf(
        Item.Info(LockNames.pinOff.get(lang)),
        Item.Action(LockNames.setPin) { AppState.pinAsk = PinAsk(PinAsk.Mode.NEW) { say(Names.done.get(lang)) } },
    )
    Schema.gPanel -> if (Security.passSet) listOf(
        Item.Info(LockNames.passOn.get(lang).format(Security.sessionsJson(null).length())),
        Item.Action(LockNames.logoutAll) { Security.logoutAll("device"); say(Names.done.get(lang)) },
        Item.Action(LockNames.removePass) { Security.clearPassword("device"); say(Names.done.get(lang)) },
    ) else listOf(Item.Info(LockNames.passOff.get(lang)))
    Schema.gHelpers -> Support.trustedCount().let { n ->
        listOfNotNull(Item.Info(LockNames.trusted.get(lang).format(n)),
            if (n > 0) Item.Action(LockNames.forget) { Support.forgetTrusted(); say(Names.done.get(lang)) } else null)
    }
    else -> emptyList()
}

@Composable
private fun OpenRow(item: Item.Open, modifier: Modifier, open: () -> Unit) {
    RowShell(modifier, { k -> if (isActivate(k) || k == Key.DirectionRight || k == Key.DirectionLeft) { open(); true } else false }, open) {
        Text(item.icon, fontSize = 22.sp)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = Fg, fontSize = 17.sp)
            Text(item.hint, color = Mut, fontSize = 12.sp)
        }
        Text("›", color = Acc, fontSize = 22.sp)
    }
}

@Composable
private fun RowShell(modifier: Modifier, onKey: (Key) -> Boolean, onTap: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.hasFocus }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown) onKey(e.key) else false }
            .then(if (onTap != null) Modifier.clickable { onTap() } else Modifier.focusable())
            // the row the remote is on: thick ring + tinted fill (setting "focusColor"), never just a faint shade
            .background(if (focused) focusColor().copy(alpha = 0.20f) else Color(0x14FFFFFF), RoundedCornerShape(10.dp))
            .border(FocusRingWidth, if (focused) focusColor() else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) { content() }
}

private fun isActivate(k: Key) = k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter

@Composable
private fun ActionRow(label: String, modifier: Modifier, run: () -> Unit) {
    RowShell(modifier, { k -> if (isActivate(k)) { run(); true } else false }, run) {
        Text(label, color = Acc, fontSize = 16.sp)
    }
}

@Composable
private fun FieldRow(f: Field, lang: String, modifier: Modifier) {
    val label = f.label.get(lang)
    if (f is FText) {
        val focus = LocalFocusManager.current
        var focused by remember { mutableStateOf(false) }
        Column(modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }) {
            Text(label, color = if (focused) Acc else Mut, fontSize = 13.sp)
            OutlinedTextField(
                value = Settings.str(f.key),
                onValueChange = { Settings.set(f.key, it) },
                singleLine = true,
                // the remote must be able to leave the text field: up/down move focus instead of the cursor
                modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> focus.moveFocus(FocusDirection.Down)
                        Key.DirectionUp -> focus.moveFocus(FocusDirection.Up)
                        else -> false
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.moveFocus(FocusDirection.Down) }),
            )
        }
        return
    }
    val value = Settings.str(f.key)
    fun adjust(dir: Int): Boolean {
        when (f) {
            is FInt -> Settings.set(f.key, (value.toInt() + dir * f.step).coerceIn(f.min, f.max).toString())
            is FBool -> Settings.set(f.key, (value != "true").toString())
            is FChoice -> {
                val i = f.options.indexOfFirst { it.first == value }.coerceAtLeast(0)
                Settings.set(f.key, f.options[(i + dir + f.options.size) % f.options.size].first)
            }
            is FColor -> {
                val p = Schema.palette
                val i = p.indexOf(value.uppercase())
                val n = if (i < 0) 0 else (i + dir + p.size) % p.size
                Settings.set(f.key, p[n])
            }
            is FText -> return false
        }
        return true
    }
    RowShell(modifier, { k ->
        when {
            k == Key.DirectionRight -> adjust(1)
            k == Key.DirectionLeft -> adjust(-1)
            isActivate(k) && (f is FBool) -> adjust(1)
            isActivate(k) -> adjust(1)
            else -> false
        }
    }, { adjust(1) }) {
        Text(label, color = Fg, fontSize = 15.sp, modifier = Modifier.weight(1f))
        when (f) {
            is FColor -> {
                Box(Modifier.size(22.dp).background(Settings.color(f.key), RoundedCornerShape(6.dp)).border(1.dp, Mut, RoundedCornerShape(6.dp)))
                Spacer(Modifier.size(8.dp))
                Stepper(value) { adjust(it) }
            }
            is FBool -> Text(if (value == "true") "● ON" else "○ OFF", color = if (value == "true") Acc else Mut, fontSize = 15.sp)
            is FChoice -> Stepper(f.options.first { it.first == value }.second.get(lang)) { adjust(it) }
            is FInt -> Stepper("$value${f.unit}") { adjust(it) }
            is FText -> {}
        }
    }
}

/** "‹ value ›": the arrows are tap targets for touch screens (the remote uses left/right). */
@Composable
private fun Stepper(value: String, step: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("‹", color = Acc, fontSize = 20.sp, modifier = Modifier.tapOnly { step(-1) }.padding(horizontal = 8.dp))
        Text(value, color = Acc, fontSize = 15.sp)
        Text("›", color = Acc, fontSize = 20.sp, modifier = Modifier.tapOnly { step(1) }.padding(horizontal = 8.dp))
    }
}
