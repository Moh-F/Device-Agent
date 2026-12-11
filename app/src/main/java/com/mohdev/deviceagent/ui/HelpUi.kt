// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.mohdev.deviceagent.core.Qr
import com.mohdev.deviceagent.core.SecRules
import com.mohdev.deviceagent.core.Settings
import com.mohdev.deviceagent.core.Support
import com.mohdev.deviceagent.core.Tri

object HelpNames {
    val ask = Tri("طلب مساعدة عن بعد", "Get remote help", "Fernhilfe anfordern")
    val title = Tri("مساعدة عن بعد", "Remote help", "Fernhilfe")
    val how = Tri("أعطِ هذا الرمز لمن يساعدك. يفتح %s ويُدخل الرمز، أو يمسح الرمز المربع.", "Give this code to the person helping you. They open %s and enter it, or scan the square code.", "Gib diesen Code der helfenden Person. Sie öffnet %s und gibt ihn ein oder scannt den QR-Code.")
    val connecting = Tri("جارٍ الاتصال بخادم المساعدة…", "Connecting to the help server…", "Verbinde mit dem Hilfe-Server…")
    val online = Tri("جاهز: بانتظار من يساعدك", "Ready: waiting for your helper", "Bereit: wartet auf die helfende Person")
    val failed = Tri("لا اتصال بخادم المساعدة، إعادة المحاولة…", "No connection to the help server, retrying…", "Keine Verbindung zum Hilfe-Server, neuer Versuch…")
    val connected = Tri("متصل الآن:", "Connected now:", "Jetzt verbunden:")
    val stop = Tri("إيقاف المساعدة", "Stop help", "Hilfe beenden")
    val revoke = Tri("إلغاء", "Remove", "Entfernen")
    val always = Tri("متاح دائماً", "Always available", "Immer verfügbar")
    val alwaysOn = Tri("متاح دائماً: نفس الرمز بعد إعادة التشغيل", "Always available: same code after restarts", "Immer verfügbar: gleicher Code nach Neustarts")
    val wants = Tri("%s يريد مساعدتك.", "%s wants to help you.", "%s möchte dir helfen.")
    val wantsDetail = Tri("اختر ماذا يستطيع أن يفعل. وافق فقط إذا كنت تعرف هذا الشخص. ستظهر علامة حمراء طالما يشاهد الشاشة.",
        "Choose what they may do. Only allow people you know. A red badge shows while they watch the screen.",
        "Wähle, was die Person darf. Nur Personen erlauben, die du kennst. Ein roter Hinweis erscheint, solange sie zusieht.")
    val levels = listOf(
        SecRules.Level.VIEW to Tri("مشاهدة فقط", "View only", "Nur ansehen"),
        SecRules.Level.CONTROL to Tri("مشاهدة وتحكم", "View and control", "Ansehen und steuern"),
        SecRules.Level.APPS to Tri("تحكم وتطبيقات", "Control and apps", "Steuern und Apps"),
    )
    val alwaysFor = Tri("السماح دائماً لهذا الشخص (%s يوماً)", "Always allow this person (%s days)", "Dieser Person immer erlauben (%s Tage)")
    val allowOnce = Tri("السماح هذه المرة", "Allow this time", "Dieses Mal erlauben")
    val allowAlways = Tri("السماح دائماً لهذا الشخص", "Always allow this person", "Dieser Person immer erlauben")
    val deny = Tri("رفض", "Decline", "Ablehnen")
    val from = Tri("من: %s", "From: %s", "Von: %s")
}

/** Code card shown instead of the home-network QR while remote help is on. */
@Composable
fun HelpCard(qrSize: Dp, acc: Color, fg: Color, muted: Color) {
    val lang = Settings.lang()
    val code = Support.code
    val url = Support.helpUrl()
    Column(Modifier.widthIn(max = qrSize + 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(HelpNames.title.get(lang), color = acc, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(if (code.isEmpty()) "··· ··· ···" else code.chunked(3).joinToString(" "), color = fg, fontSize = 40.sp,
                fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
        }
        Spacer(Modifier.height(6.dp))
        val qr = remember(url) { if (url.isEmpty()) null else Qr.bitmap(url)?.asImageBitmap() }
        Box(Modifier.size(qrSize * 0.62f).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(8.dp), contentAlignment = Alignment.Center) {
            if (qr != null) Image(qr, contentDescription = url, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(HelpNames.how.get(lang).format(Support.host()), color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        val st = when (Support.state) {
            Support.State.ONLINE -> HelpNames.online
            Support.State.ERROR -> HelpNames.failed
            else -> HelpNames.connecting
        }
        Text(st.get(lang), color = if (Support.state == Support.State.ONLINE) acc else muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (Support.helpers.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(HelpNames.connected.get(lang), color = fg, fontSize = 14.sp)
            Support.helpers.toList().forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(h.name + " · " + (HelpNames.levels.firstOrNull { it.first == h.level }?.second?.get(lang) ?: ""), color = fg, fontSize = 14.sp)
                    TextButton(onClick = { Support.revoke(h) }, modifier = Modifier.focusRing(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text(HelpNames.revoke.get(lang), color = acc, fontSize = 13.sp)
                    }
                }
            }
        }
        if (Settings.bool("supportAlways")) Text(HelpNames.alwaysOn.get(lang), color = muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { Settings.set("supportAlways", "false"); Support.stop() }, modifier = Modifier.focusRing(), shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, acc.copy(alpha = 0.6f)), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                Text(HelpNames.stop.get(lang), color = acc, fontSize = 13.sp)
            }
            if (!Settings.bool("supportAlways")) {
                OutlinedButton(onClick = { guarded { Settings.set("supportAlways", "true"); Support.stop(end = false); Support.start() } }, modifier = Modifier.focusRing(), shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, acc.copy(alpha = 0.6f)), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                    Text(HelpNames.always.get(lang), color = acc, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Asks the owner before a helper gets in. Works with the remote (focus starts on "Allow this time"). */
@Composable
fun HelpConsentDialog() {
    val r = Support.pending.firstOrNull() ?: return
    val lang = Settings.lang()
    val first = remember(r.id) { FocusRequester() }
    LaunchedEffect(r.id) { runCatching { first.requestFocus() } }
    var level by remember(r.id) { mutableStateOf(SecRules.Level.of(Settings.str("helperLevel"))) }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(HelpNames.wants.get(lang).format(r.name)) },
        text = {
            Column {
                Text(HelpNames.wantsDetail.get(lang))
                if (r.from.isNotEmpty()) Text(HelpNames.from.get(lang).format(r.from), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Text(LockNames.level.get(lang), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HelpNames.levels.forEach { (lv, label) ->
                        val on = level == lv
                        OutlinedButton(onClick = { level = lv }, modifier = Modifier.focusRing(), shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(if (on) 2.dp else 1.dp, if (on) Color(0xFF22D3EE) else Color(0x6694A3B8)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text((if (on) "● " else "") + label.get(lang), fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                Button(onClick = { Support.answer(r, Support.Answer.ONCE, level) }, modifier = Modifier.focusRing().focusRequester(first)) { Text(HelpNames.allowOnce.get(lang)) }
                TextButton(onClick = { guarded { Support.answer(r, Support.Answer.ALWAYS, level) } }, modifier = Modifier.focusRing()) {
                    Text(HelpNames.alwaysFor.get(lang).format(Settings.int("trustDays")))
                }
                TextButton(onClick = { Support.answer(r, Support.Answer.DENY) }, modifier = Modifier.focusRing()) { Text(HelpNames.deny.get(lang)) }
            }
        },
    )
}
