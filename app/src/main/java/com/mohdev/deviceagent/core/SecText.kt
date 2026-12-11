// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

/** Texts of the security layer (device dialogs and the browser login page). */
object SecText {
    val loginTitle = Tri("لوحة التحكم محمية بكلمة سر.", "The control page is protected by a password.", "Die Steuerseite ist mit einem Passwort geschützt.")
    val password = Tri("كلمة السر", "Password", "Passwort")
    val login = Tri("دخول", "Log in", "Anmelden")
    val wrong = Tri("كلمة السر خاطئة", "Wrong password", "Falsches Passwort")
    val wait = Tri("محاولات كثيرة. انتظر %s ثانية.", "Too many tries. Wait %s seconds.", "Zu viele Versuche. %s Sekunden warten.")
    val needLink = Tri("افتح الرابط من شاشة الجهاز (رمز QR) أولاً.", "Open the link from the device screen (QR code) first.", "Zuerst den Link vom Gerätebildschirm (QR-Code) öffnen.")
}
