// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import com.mohdev.deviceagent.core.Tri

object Names {
    val hint = Tri("زر OK أو القائمة = الإعدادات", "Press OK or Menu = settings", "OK oder Menü = Einstellungen")
    val loadingStep = Tri("تحميل الإعدادات", "Loading settings", "Einstellungen laden")
    val startupStep = Tri("تهيئة التطبيق", "Starting up", "App wird gestartet")
    val updateStep = Tri("فحص التحديثات", "Checking for updates", "Nach Updates suchen")
    val update = Tri("تحديث", "Update", "Aktualisieren")
    val later = Tri("لاحقاً", "Later", "Später")
    val skip = Tri("تخطي هذا الإصدار", "Skip this version", "Version überspringen")
    val close = Tri("إغلاق", "Close", "Schließen")
    val settings = Tri("الإعدادات", "Settings", "Einstellungen")
    val checkUpdate = Tri("فحص التحديث الآن", "Check for updates now", "Jetzt nach Updates suchen")
    val viewLog = Tri("عرض سجل الأخطاء", "View log", "Protokoll anzeigen")
    val clearLog = Tri("مسح السجل", "Clear log", "Protokoll löschen")
    val reset = Tri("إعادة الإعدادات الافتراضية", "Reset all settings", "Alle Einstellungen zurücksetzen")
    val upToDate = Tri("لا يوجد تحديث", "You are up to date", "Sie sind auf dem neuesten Stand")
    val done = Tri("تم", "Done", "Fertig")
    val lanOpen = Tri("افتح من متصفح الهاتف:", "Open on your phone:", "Auf dem Handy öffnen:")
    val testAdb = Tri("اختبار اتصال ADB الذاتي", "Test self-ADB connection", "Selbst-ADB testen")
    val adbOk = Tri("ADB يعمل ✓", "ADB works ✓", "ADB funktioniert ✓")
    val adbFail = Tri("ADB غير متاح. فعّل تصحيح ADB / تصحيح الشبكة ووافق على الطلب على الشاشة.", "ADB not available. Turn on ADB / network debugging and accept the prompt on screen.", "ADB nicht verfügbar. ADB-/Netzwerk-Debugging einschalten und die Abfrage bestätigen.")
    val wait = Tri("لحظة… (وافق على طلب التصحيح إن ظهر)", "One moment… (accept the debugging prompt if shown)", "Moment… (Debugging-Abfrage bestätigen, falls sichtbar)")
    val newToken = Tri("تجديد رمز الدخول (يُبطل الروابط القديمة)", "Renew access token (old links stop working)", "Zugangstoken erneuern (alte Links ungültig)")
    val resetAdbKey = Tri("إعادة تعيين مفتاح ADB", "Reset ADB key", "ADB-Schlüssel zurücksetzen")
    val openFrom = Tri("امسح الرمز بالجوال أو افتح العنوان من أي متصفح على نفس الشبكة:", "Scan the code with your phone or open the address in any browser on the same network:", "Code mit dem Handy scannen oder Adresse in einem Browser im selben Netz öffnen:")
    val agentOff = Tri("الوكيل متوقف. شغّله من الإعدادات.", "The agent is off. Turn it on in settings.", "Agent ist aus. In den Einstellungen einschalten.")
    val adbState = Tri("حالة ADB الذاتي", "Self-ADB status", "Selbst-ADB-Status")
    val privacy = Tri("لا يتم جمع أي بيانات. الإعدادات محفوظة على الجهاز فقط.", "No data is collected. Settings stay on this device.", "Es werden keine Daten erhoben. Einstellungen bleiben auf dem Gerät.")
}
