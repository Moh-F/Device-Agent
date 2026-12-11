// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import android.view.KeyEvent as AKey
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.mohdev.deviceagent.core.SecRules
import com.mohdev.deviceagent.core.Security
import com.mohdev.deviceagent.core.Settings
import com.mohdev.deviceagent.core.Tri
import kotlinx.coroutines.delay

object LockNames {
    val enter = Tri("أدخل رمز التطبيق", "Enter the app PIN", "App-PIN eingeben")
    val newPin = Tri("رمز جديد (4 إلى 8 أرقام)", "New PIN (4 to 8 digits)", "Neue PIN (4 bis 8 Ziffern)")
    val confirm = Tri("أعد إدخال الرمز للتأكيد", "Enter the PIN again to confirm", "PIN zur Bestätigung erneut eingeben")
    val mismatch = Tri("الرمزان غير متطابقين، ابدأ من جديد", "The PINs do not match, start again", "Die PINs stimmen nicht überein, neu beginnen")
    val digits = Tri("الرمز من 4 إلى 8 أرقام", "The PIN has 4 to 8 digits", "Die PIN hat 4 bis 8 Ziffern")
    val wrong = Tri("رمز خاطئ (بقي %s قبل الانتظار)", "Wrong PIN (%s left before a wait)", "Falsche PIN (noch %s vor einer Wartezeit)")
    val wait = Tri("محاولات كثيرة. حاول بعد %s ثانية", "Too many tries. Try again in %s s", "Zu viele Versuche. In %s s erneut versuchen")
    val cancel = Tri("إلغاء", "Cancel", "Abbrechen")
    val bio = Tri("البصمة / الوجه", "Fingerprint / face", "Fingerabdruck / Gesicht")
    val bioTitle = Tri("فتح وكيل الأجهزة", "Unlock Device Agent", "Device Agent entsperren")
    val usePin = Tri("استخدم الرمز", "Use PIN", "PIN verwenden")
    val show = Tri("🔒 إظهار رابط التحكم", "🔒 Show control link", "🔒 Steuer-Link anzeigen")
    val hidden = Tri("الرابط مخفي حتى يُدخل رمز التطبيق", "The link is hidden until the app PIN is entered", "Der Link ist bis zur App-PIN verborgen")
    val setPin = Tri("تعيين رمز للتطبيق", "Set an app PIN", "App-PIN festlegen")
    val changePin = Tri("تغيير رمز التطبيق", "Change the app PIN", "App-PIN ändern")
    val removePin = Tri("إزالة رمز التطبيق", "Remove the app PIN", "App-PIN entfernen")
    val pinOn = Tri("التطبيق مقفل برمز: الإعدادات والرابط و«دائماً» تحتاج الرمز.", "The app is locked: settings, link and \"always\" need the PIN.", "Die App ist gesperrt: Einstellungen, Link und „immer“ brauchen die PIN.")
    val pinOff = Tri("لا يوجد رمز: أي شخص بيده الريموت يفتح الإعدادات.", "No PIN: anyone with the remote can open the settings.", "Keine PIN: jeder mit der Fernbedienung öffnet die Einstellungen.")
    val passOn = Tri("لوحة التحكم تطلب كلمة سر (تُغيَّر من اللوحة نفسها، قسم الحماية). متصفحات مسجّلة: %s", "The control page asks for a password (change it on the page, Security). Signed-in browsers: %s", "Die Steuerseite verlangt ein Passwort (auf der Seite unter Sicherheit änderbar). Angemeldete Browser: %s")
    val passOff = Tri("لا توجد كلمة سر: من معه الرابط يتحكم بالجهاز. عيّنها من لوحة التحكم ← الوكيل ← الحماية.", "No password: whoever has the link controls the device. Set one on the control page → Agent → Security.", "Kein Passwort: wer den Link hat, steuert das Gerät. Auf der Steuerseite → Agent → Sicherheit festlegen.")
    val logoutAll = Tri("تسجيل خروج كل المتصفحات", "Sign out every browser", "Alle Browser abmelden")
    val removePass = Tri("إزالة كلمة سر لوحة التحكم", "Remove the control page password", "Passwort der Steuerseite entfernen")
    val trusted = Tri("أشخاص «مسموح دائماً»: %s", "People with \"always allow\": %s", "Personen mit „immer erlauben“: %s")
    val forget = Tri("إلغاء «السماح دائماً» للجميع", "Remove \"always allow\" for everyone", "„Immer erlauben“ für alle entfernen")
    val level = Tri("الصلاحية:", "Permission:", "Berechtigung:")
}

class PinAsk(val mode: Mode, val onOk: () -> Unit) { enum class Mode { UNLOCK, NEW } }

/** Runs [run] now, or after the app PIN (or fingerprint) when the app is locked. */
fun guarded(run: () -> Unit) {
    if (!Security.locked()) run() else AppState.pinAsk = PinAsk(PinAsk.Mode.UNLOCK, run)
}

private fun canBio(a: FragmentActivity): Boolean =
    BiometricManager.from(a).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

private fun showBio(a: FragmentActivity, lang: String, ok: () -> Unit) {
    runCatching {
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { ok() }
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(LockNames.bioTitle.get(lang)).setNegativeButtonText(LockNames.usePin.get(lang))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK).build())
    }
}

/** PIN pad for the remote (digits, OK) and touch; number keys of the remote type directly. */
@Composable
fun PinDialog() {
    val ask = AppState.pinAsk ?: return
    val lang = Settings.lang()
    var entered by remember(ask) { mutableStateOf("") }
    var firstPin by remember(ask) { mutableStateOf<String?>(null) }
    var msg by remember(ask) { mutableStateOf("") }
    val activity = LocalContext.current as? FragmentActivity
    val bio = ask.mode == PinAsk.Mode.UNLOCK && Settings.bool("useBiometric") && activity != null && remember(activity) { canBio(activity) }
    fun done() { AppState.pinAsk = null; ask.onOk() }
    fun waitMsg(ms: Long) = LockNames.wait.get(lang).format((ms + 999) / 1000)
    fun submit() {
        val e = entered
        entered = ""
        when (ask.mode) {
            PinAsk.Mode.UNLOCK -> when (val r = Security.checkPin(e)) {
                is Security.PinResult.Ok -> done()
                is Security.PinResult.Wrong -> msg = LockNames.wrong.get(lang).format(r.left)
                is Security.PinResult.Wait -> msg = waitMsg(r.ms)
            }
            PinAsk.Mode.NEW -> when {
                firstPin == null && !SecRules.pinValid(e) -> msg = LockNames.digits.get(lang)
                firstPin == null -> { firstPin = e; msg = LockNames.confirm.get(lang) }
                firstPin == e -> { Security.setPin(e); done() }
                else -> { firstPin = null; msg = LockNames.mismatch.get(lang) }
            }
        }
    }
    fun type(d: Char) { if (entered.length < SecRules.PIN_MAX) entered += d }
    LaunchedEffect(ask) {
        if (ask.mode == PinAsk.Mode.UNLOCK) Security.pinWaitMs().takeIf { it > 0 }?.let { msg = waitMsg(it) }
        if (bio && activity != null) { delay(200); showBio(activity, lang) { Security.biometricOk(); done() } }
    }
    val first = remember(ask) { FocusRequester() }
    LaunchedEffect(ask) { delay(150); runCatching { first.requestFocus() } }

    AlertDialog(
        onDismissRequest = { AppState.pinAsk = null },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (ask.mode == PinAsk.Mode.NEW) (if (firstPin == null) LockNames.newPin else LockNames.confirm).get(lang) else LockNames.enter.get(lang)) },
        text = {
            Column(
                Modifier.onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val c = ev.key.nativeKeyCode
                    when {
                        c in AKey.KEYCODE_0..AKey.KEYCODE_9 -> { type('0' + (c - AKey.KEYCODE_0)); true }
                        c in AKey.KEYCODE_NUMPAD_0..AKey.KEYCODE_NUMPAD_9 -> { type('0' + (c - AKey.KEYCODE_NUMPAD_0)); true }
                        c == AKey.KEYCODE_DEL -> { entered = entered.dropLast(1); true }
                        else -> false
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(if (entered.isEmpty()) "–" else "●".repeat(entered.length), fontSize = 30.sp, letterSpacing = 6.sp, fontWeight = FontWeight.Bold)
                    Text(msg, color = Color(0xFFF59E0B), fontSize = 14.sp, modifier = Modifier.height(40.dp))
                    val keys = listOf("123", "456", "789", "⌫0✓")
                    keys.forEachIndexed { ri, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEachIndexed { ci, k ->
                                val m = if (ri == 0 && ci == 0) Modifier.focusRequester(first) else Modifier
                                Button(
                                    onClick = { when (k) { '⌫' -> entered = entered.dropLast(1); '✓' -> submit(); else -> type(k) } },
                                    modifier = m.focusRing(RoundedCornerShape(16.dp)).size(width = 76.dp, height = 56.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) { Text(k.toString(), fontSize = 22.sp) }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                if (bio && activity != null) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { showBio(activity, lang) { Security.biometricOk(); done() } }, modifier = Modifier.focusRing()) { Text("☝ " + LockNames.bio.get(lang)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { AppState.pinAsk = null }, modifier = Modifier.focusRing()) { Text(LockNames.cancel.get(lang)) } },
    )
}
