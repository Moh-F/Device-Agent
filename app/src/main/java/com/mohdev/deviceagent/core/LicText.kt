// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Licence texts in ar / en / de (agent screen, settings and the page the browser gets without a licence). */
object LicText {
    val title = Tri("الترخيص", "Licence", "Lizenz")
    val hint = Tri("التجربة، ترخيص هذا الجهاز، كود التفعيل", "Trial, licence of this device, activation code", "Testphase, Lizenz dieses Geräts, Aktivierungscode")
    val device = Tri("رقم الجهاز", "Device number", "Gerätenummer")
    val key = Tri("مفتاح الترخيص (للنقل)", "Licence key (to move it)", "Lizenzschlüssel (zum Umziehen)")
    val keyHint = Tri("احتفظ به: بواسطته تنقل الترخيص لجهاز جديد.", "Write it down: with it you can move the licence to a new device.", "Notieren: damit ziehen Sie die Lizenz auf ein neues Gerät um.")
    val free = Tri("مجاني (لا يحتاج ترخيصاً)", "Free (no licence needed)", "Kostenlos (keine Lizenz nötig)")
    val needCheck = Tri("يحتاج إنترنت للتحقق من الترخيص", "Needs internet to check the licence", "Braucht Internet, um die Lizenz zu prüfen")
    val trial = Tri("تجربة، باقي %s يوم", "Trial, %s days left", "Testphase, noch %s Tage")
    val active = Tri("مفعّل حتى %s", "Active until %s", "Aktiv bis %s")
    val grace = Tri("منتهٍ، باقي %s يوم مهلة", "Expired, %s days of grace left", "Abgelaufen, noch %s Tage Kulanz")
    val expired = Tri("منتهٍ", "Expired", "Abgelaufen")
    val blocked = Tri("محظور", "Blocked", "Gesperrt")
    val redeem = Tri("أدخل كود التفعيل", "Enter activation code", "Aktivierungscode eingeben")
    val redeemHint = Tri("12 حرفاً ورقماً، مثل AB12-CD34-EF56", "12 letters and digits, e.g. AB12-CD34-EF56", "12 Buchstaben und Ziffern, z. B. AB12-CD34-EF56")
    val transfer = Tri("انقل ترخيصي لهذا الجهاز", "Move my licence to this device", "Meine Lizenz auf dieses Gerät umziehen")
    val transferHint = Tri("أدخل مفتاح الترخيص من جهازك القديم", "Enter the licence key from your old device", "Lizenzschlüssel des alten Geräts eingeben")
    val request = Tri("اطلب تمديد التجربة", "Ask for a longer trial", "Längere Testphase anfragen")
    val requestMove = Tri("اطلب نقلاً إضافياً", "Ask for one more move", "Einen weiteren Umzug anfragen")
    val requestSent = Tri("أُرسل الطلب. ستظهر الإجابة هنا بعد الموافقة.", "Request sent. The answer appears here once approved.", "Anfrage gesendet. Die Antwort erscheint hier nach Freigabe.")
    val checkNow = Tri("تحقق الآن", "Check now", "Jetzt prüfen")
    val ok = Tri("تم تحديث الترخيص", "Licence updated", "Lizenz aktualisiert")
    val send = Tri("إرسال", "Send", "Senden")
    val cancel = Tri("إلغاء", "Cancel", "Abbrechen")
    val needed = Tri("التحكم عن بعد يحتاج ترخيصاً", "Remote control needs a licence", "Fernsteuerung braucht eine Lizenz")
    val neededMsg = Tri(
        "الوكيل يعمل، لكن صفحة التحكم والبث والمساعدة عن بعد متوقفة حتى يُفعَّل الترخيص. إعداداتك محفوظة. أدخل كود التفعيل أو اطلب تمديد التجربة.",
        "The agent runs, but the control page, live view and remote help are paused until the licence is active. Your settings stay saved. Enter an activation code or ask for a longer trial.",
        "Der Agent läuft, aber Steuerseite, Live-Bild und Fernhilfe pausieren, bis die Lizenz aktiv ist. Ihre Einstellungen bleiben erhalten. Geben Sie einen Aktivierungscode ein oder fragen Sie eine längere Testphase an.",
    )
    val pageTitle = needed
    val pageMsg = Tri(
        "التحكم بهذا الجهاز متوقف حتى يُفعَّل ترخيصه. على الجهاز نفسه: الإعدادات ← الترخيص (كود التفعيل أو طلب تمديد التجربة).",
        "Control of this device is paused until its licence is active. On the device itself: Settings → Licence (activation code or ask for a longer trial).",
        "Die Steuerung dieses Geräts pausiert, bis seine Lizenz aktiv ist. Am Gerät selbst: Einstellungen → Lizenz (Aktivierungscode oder längere Testphase anfragen).",
    )
    val errCode = Tri("الكود غير صحيح", "Code not found", "Code nicht gefunden")
    val errUsed = Tri("هذا الكود مستخدم من قبل", "This code was already used", "Dieser Code wurde schon benutzt")
    val errKey = Tri("مفتاح الترخيص غير صحيح", "Licence key not found", "Lizenzschlüssel nicht gefunden")
    val errLimit = Tri("نُقل هذا الترخيص %s مرات هذه السنة.", "This licence was already moved %s times this year.", "Diese Lizenz wurde dieses Jahr schon %s-mal umgezogen.")
    val errWait = Tri("محاولات كثيرة. حاول بعد 15 دقيقة.", "Too many tries. Try again in 15 minutes.", "Zu viele Versuche. In 15 Minuten erneut versuchen.")
    val errNet = Tri("لا اتصال بخادم التراخيص", "No connection to the licence server", "Keine Verbindung zum Lizenzserver")
    val errSign = Tri("رد الخادم غير صالح", "The server answer is not valid", "Die Serverantwort ist ungültig")
    val errUnknown = Tri("الجهاز غير معروف بعد عند الخادم: اضغط «تحقق الآن» أولاً", "The server does not know this device yet: press \"Check now\" first", "Der Server kennt dieses Gerät noch nicht: zuerst \"Jetzt prüfen\" drücken")

    /** The licence state as one line. Digits stay western (0-9) in every language. */
    fun state(lang: String): String {
        val s = License.state
        return when {
            !License.enabled || s.st == "off" -> free.get(lang)
            s.st == "unknown" || s.st == "needcheck" -> needCheck.get(lang)
            s.st == "trial" -> trial.get(lang).format(s.days.toString())
            s.st == "active" -> active.get(lang).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(License.payload?.exp ?: 0)))
            s.st == "grace" -> grace.get(lang).format(s.days.toString())
            s.st == "blocked" -> blocked.get(lang)
            else -> expired.get(lang)
        }
    }

    fun error(lang: String, e: Throwable): String {
        val le = e as? LicError
        return when (le?.error ?: "net") {
            "code" -> errCode.get(lang)
            "used" -> errUsed.get(lang)
            "key" -> errKey.get(lang)
            "wait" -> errWait.get(lang)
            "sign" -> errSign.get(lang)
            "unknown" -> errUnknown.get(lang)
            "limit" -> errLimit.get(lang).format(le!!.limit.toString())
            else -> errNet.get(lang)
        }
    }
}
