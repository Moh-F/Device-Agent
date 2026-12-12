// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import androidx.core.os.LocaleListCompat
import org.json.JSONObject
import java.util.Locale

/** Schema: ONE definition drives the TV settings panel AND the phone/browser control page. */
sealed class Field(val key: String, val group: Tri, val label: Tri)
class FInt(key: String, group: Tri, label: Tri, val def: Int, val min: Int, val max: Int, val step: Int = 1, val unit: String = "") : Field(key, group, label)
class FBool(key: String, group: Tri, label: Tri, val def: Boolean) : Field(key, group, label)
class FColor(key: String, group: Tri, label: Tri, val def: String) : Field(key, group, label)
class FChoice(key: String, group: Tri, label: Tri, val def: String, val options: List<Pair<String, Tri>>) : Field(key, group, label)
class FText(key: String, group: Tri, label: Tri, val def: String) : Field(key, group, label)

object Schema {
    // Sub-groups (headers inside a section). Order inside a group = order in [fields].
    private val gAccess = Tri("الوصول من المتصفح", "Browser access", "Zugriff im Browser")
    private val gStream = Tri("البث المباشر", "Live view", "Live-Ansicht")
    private val gStart = Tri("التشغيل التلقائي", "Automatic start", "Automatischer Start")
    private val gExpert = Tri("للخبراء", "Experts", "Experten")
    private val gColors = Tri("الألوان", "Colors", "Farben")
    private val gText = Tri("النصوص والأرقام", "Text & digits", "Text & Ziffern")
    private val gLayout = Tri("الشاشة", "Screen", "Bildschirm")
    private val gLang = Tri("اللغة", "Language", "Sprache")
    private val gUpdates = Tri("التحديثات", "Updates", "Updates")
    private val gPrivacy = Tri("الخصوصية", "Privacy", "Datenschutz")
    // security section: SettingsPanel adds the PIN / password / helper actions under these headers
    val gLock = Tri("قفل التطبيق على هذا الجهاز", "App lock on this device", "App-Sperre auf diesem Gerät")
    val gPanel = Tri("كلمة سر لوحة التحكم", "Control page password", "Passwort der Steuerseite")
    val gHelpers = Tri("المساعدون عن بعد", "Remote helpers", "Fernhelfer")

    /** Main sections of the settings menu, each with its sub-groups (TV panel and phone page). */
    class Section(val id: String, val icon: String, val title: Tri, val groups: List<Tri>)

    val sections = listOf(
        Section("control", "🎮", Tri("التحكم والوصول", "Control & access", "Steuerung & Zugriff"), listOf(gAccess, gStream, gStart, gExpert)),
        Section("security", "🔒", Tri("الحماية", "Security", "Sicherheit"), listOf(gLock, gPanel, gHelpers)),
        Section("look", "🎨", Tri("المظهر", "Appearance", "Darstellung"), listOf(gColors, gText, gLayout)),
        Section("system", "⚙", Tri("النظام", "System", "System"), listOf(gLang, gUpdates, gPrivacy)),
    )

    fun sectionOf(f: Field): Section = sections.first { f.group in it.groups }

    val presets = listOf(
        "midnight" to Tri("منتصف الليل", "Midnight", "Mitternacht"),
        "ocean" to Tri("محيط", "Ocean", "Ozean"),
        "graphite" to Tri("غرافيت", "Graphite", "Graphit"),
        "light" to Tri("فاتح", "Light", "Hell"),
    )

    val fields: List<Field> = listOf(
        // Control & access
        FBool("lanServer", gAccess, Tri("التحكم بالجهاز من المتصفح", "Browser control of this device", "Gerätesteuerung im Browser"), true),
        FBool("supportAlways", gAccess, Tri("مساعدة عن بعد متاحة دائماً (نفس الرمز، للأشخاص الموثوقين)", "Remote help always available (same code, for trusted people)", "Fernhilfe immer verfügbar (gleicher Code, für vertraute Personen)"), false),
        FText("gateway", gAccess, Tri("بوابة Tailscale لجهاز آخر (رابط وكيله، مثل Fire TV)", "Tailscale gateway for another device (its agent link, e.g. Fire TV)", "Tailscale-Gateway für ein anderes Gerät (Agent-Link, z. B. Fire TV)"), ""),
        FText("relay", gAccess, Tri("جهاز وسيط للتحكم (رابط وكيل على جهاز آخر، لـ Fire TV)", "Control relay (link of an agent on another device, for Fire TV)", "Steuer-Relais (Link eines Agenten auf einem anderen Gerät, für Fire TV)"), ""),
        FText("samsungTv", gAccess, Tri("شاشة سامسونغ للتحكم (عنوان IP، مثل 192.168.178.50)", "Samsung TV to control (IP address, e.g. 192.168.178.50)", "Samsung-TV zum Steuern (IP-Adresse, z. B. 192.168.178.50)"), ""),
        FChoice("streamQuality", gStream, Tri("جودة البث المباشر", "Live view quality", "Qualität der Live-Ansicht"), "medium",
            listOf("low" to Tri("منخفضة (للإنترنت البطيء)", "Low (slow internet)", "Niedrig (langsames Internet)"), "medium" to Tri("متوسطة 720p", "Medium 720p", "Mittel 720p"), "high" to Tri("عالية 1080p", "High 1080p", "Hoch 1080p"))),
        FBool("autoStart", gStart, Tri("تشغيل الوكيل تلقائياً بعد إعادة التشغيل والتحديث", "Start the agent after reboot and update", "Agent nach Neustart und Update starten"), true),
        FText("relayUrl", gExpert, Tri("خادم المساعدة عن بعد", "Remote help server", "Fernhilfe-Server"), "https://device-agent-relay.moh-online83.workers.dev"),
        FBool("allowShell", gExpert, Tri("السماح بأوامر Shell حرّة", "Allow free shell commands", "Freie Shell-Befehle erlauben"), false),

        // Security (secrets themselves are not settings: see core/Security.kt)
        FInt("lockMinutes", gLock, Tri("يبقى التطبيق مفتوحاً بعد الرمز", "App stays open after the PIN", "App bleibt nach der PIN offen"), 5, 1, 60, 1, " min"),
        FBool("useBiometric", gLock, Tri("فتح بالبصمة أو الوجه (الجوال)", "Unlock with fingerprint or face (phones)", "Mit Fingerabdruck oder Gesicht entsperren (Handys)"), true),
        FBool("loginNotify", gPanel, Tri("رسالة على الشاشة عند كل دخول جديد للوحة", "On-screen message for every new control-page login", "Bildschirmmeldung bei jeder neuen Anmeldung"), true),
        FChoice("helperLevel", gHelpers, Tri("الصلاحية المقترحة عند الموافقة", "Suggested permission when allowing", "Vorgeschlagene Berechtigung beim Erlauben"), "control",
            listOf("view" to Tri("مشاهدة فقط", "View only", "Nur ansehen"), "control" to Tri("مشاهدة وتحكم", "View and control", "Ansehen und steuern"),
                "apps" to Tri("تحكم وتطبيقات", "Control and apps", "Steuern und Apps"))),
        FInt("trustDays", gHelpers, Tri("مدة «السماح دائماً»", "\"Always allow\" lasts", "„Immer erlauben“ gilt"), 30, 1, 365, 1, " d"),
        FBool("shareBadge", gHelpers, Tri("علامة «الشاشة مشاركة» أثناء المشاهدة", "\"Screen shared\" badge while watched", "Hinweis „Bildschirm geteilt“ beim Zusehen"), true),
        FBool("showPointer", gHelpers, Tri("إظهار مؤشر المتحكم واسمه على الشاشة", "Show the controller's pointer and name on screen", "Zeiger und Namen des Steuernden anzeigen"), true),

        // Appearance
        FChoice("preset", gColors, Tri("نمط جاهز (يغيّر الألوان)", "Preset (sets the colors)", "Vorlage (setzt Farben)"), "midnight", presets),
        FColor("bgColor", gColors, Tri("لون الخلفية 1", "Background 1", "Hintergrund 1"), "#0B1220"),
        FColor("bg2Color", gColors, Tri("لون الخلفية 2", "Background 2", "Hintergrund 2"), "#13264A"),
        FBool("bgGradient", gColors, Tri("تدرّج الخلفية", "Background gradient", "Hintergrundverlauf"), true),
        FColor("textColor", gColors, Tri("لون النص", "Text color", "Textfarbe"), "#F1F5F9"),
        FColor("mutedColor", gColors, Tri("لون النص الثانوي", "Secondary text", "Sekundärtext"), "#94A3B8"),
        FColor("accentColor", gColors, Tri("لون التمييز", "Accent color", "Akzentfarbe"), "#22D3EE"),
        FColor("focusColor", gColors, Tri("لون إطار الاختيار (الريموت)", "Selection ring (remote)", "Auswahlrahmen (Fernbedienung)"), "#FFD60A"),
        FInt("titleSize", gText, Tri("حجم العنوان", "Title size", "Titelgröße"), 40, 20, 200, 4, "sp"),
        FChoice("digits", gText, Tri("شكل الأرقام", "Digits", "Ziffern"), "western",
            listOf("western" to Tri("0 1 2 3", "0 1 2 3", "0 1 2 3"), "arabic" to Tri("٠ ١ ٢ ٣", "٠ ١ ٢ ٣", "٠ ١ ٢ ٣"))),
        FInt("screenPad", gLayout, Tri("هامش الشاشة (Overscan)", "Screen margin (overscan)", "Bildschirmrand (Overscan)"), 48, 0, 200, 4, "dp"),
        FBool("burnIn", gLayout, Tri("حماية الشاشة (تحريك طفيف)", "Burn-in protection (tiny shift)", "Einbrennschutz (kleine Verschiebung)"), true),
        FBool("showRibbon", gLayout, Tri("شريط رقم الإصدار", "Version ribbon", "Versionsband"), true),

        // System (keep: required by the app-standards baseline)
        FChoice("language", gLang, Tri("اللغة", "Language", "Sprache"), "system",
            listOf("system" to Tri("لغة النظام", "System", "System"), "ar" to Tri("العربية", "العربية", "العربية"), "en" to Tri("English", "English", "English"), "de" to Tri("Deutsch", "Deutsch", "Deutsch"))),
        FBool("checkUpdates", gUpdates, Tri("فحص التحديث عند التشغيل", "Check for updates on start", "Beim Start nach Updates suchen"), true),
        FChoice("updateMode", gUpdates, Tri("نمط التحديث", "Update mode", "Update-Modus"), "prompt",
            listOf("prompt" to Tri("اسألني", "Ask me", "Nachfragen"), "auto" to Tri("نزّل تلقائياً ثم اسأل", "Auto-download, then ask", "Auto-Download, dann fragen"))),
        FBool("stats", gPrivacy, Tri("إحصاءات مجهولة وتقارير الأخطاء (بدون بيانات شخصية)", "Anonymous statistics and error reports (no personal data)", "Anonyme Statistik und Fehlerberichte (keine persönlichen Daten)"), true),
    )

    private val byKey = fields.associateBy { it.key }
    fun get(key: String): Field? = byKey[key]

    fun default(f: Field): String = when (f) {
        is FInt -> f.def.toString()
        is FBool -> f.def.toString()
        is FColor -> f.def
        is FChoice -> f.def
        is FText -> f.def
    }

    /** Returns a valid value or null if the input must be rejected. */
    fun sanitize(f: Field, raw: String): String? = when (f) {
        is FInt -> raw.toIntOrNull()?.coerceIn(f.min, f.max)?.toString()
        is FBool -> if (raw == "true" || raw == "false") raw else null
        is FColor -> if (Regex("^#[0-9a-fA-F]{6}$").matches(raw)) raw.uppercase() else null
        is FChoice -> if (f.options.any { it.first == raw }) raw else null
        is FText -> raw.take(300)
    }

    /** Color palette the TV remote cycles through (any hex is possible from the phone page). */
    val palette = listOf(
        "#FFFFFF", "#000000", "#0B1220", "#13264A", "#0F172A", "#1E293B", "#22D3EE", "#F59E0B",
        "#10B981", "#34D399", "#38BDF8", "#818CF8", "#F472B6", "#EF4444", "#9FBFB3", "#6F8F83",
    )

    val presetColors: Map<String, Map<String, String>> = mapOf(
        "midnight" to mapOf("bgColor" to "#0B1220", "bg2Color" to "#13264A", "textColor" to "#F1F5F9", "mutedColor" to "#94A3B8", "accentColor" to "#22D3EE", "focusColor" to "#FFD60A"),
        "ocean" to mapOf("bgColor" to "#042F3A", "bg2Color" to "#0E7490", "textColor" to "#ECFEFF", "mutedColor" to "#A5F3FC", "accentColor" to "#FDE68A", "focusColor" to "#FFFFFF"),
        "graphite" to mapOf("bgColor" to "#111111", "bg2Color" to "#262626", "textColor" to "#FAFAFA", "mutedColor" to "#A3A3A3", "accentColor" to "#A78BFA", "focusColor" to "#FFD60A"),
        "light" to mapOf("bgColor" to "#F8FAFC", "bg2Color" to "#E2E8F0", "textColor" to "#0F172A", "mutedColor" to "#475569", "accentColor" to "#0E7490", "focusColor" to "#EA580C"),
    )
}

object Settings {
    private lateinit var prefs: SharedPreferences
    val values = mutableStateMapOf<String, String>()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        for (f in Schema.fields) {
            val stored = prefs.getString(f.key, null)
            values[f.key] = stored?.let { Schema.sanitize(f, it) } ?: Schema.default(f)
        }
    }

    fun str(key: String): String = values[key] ?: Schema.get(key)?.let { Schema.default(it) } ?: ""
    fun int(key: String): Int = str(key).toIntOrNull() ?: 0
    fun bool(key: String): Boolean = str(key) == "true"
    fun color(key: String): Color {
        val h = str(key).removePrefix("#")
        val v = h.toLongOrNull(16) ?: 0L
        return Color((0xFF000000L or v).toInt())
    }

    /** Effective UI language: ar / en / de. */
    fun lang(): String {
        val s = str("language")
        if (s == "ar" || s == "en" || s == "de") return s
        val l = Locale.getDefault().language
        return if (l == "ar" || l == "de") l else "en"
    }

    /** Validates and stores. Returns true if accepted. */
    fun set(key: String, raw: String, fromSystem: Boolean = false): Boolean {
        val f = Schema.get(key) ?: return false
        val v = Schema.sanitize(f, raw) ?: return false
        if (values[key] == v) return true
        values[key] = v
        prefs.edit().putString(key, v).apply()
        when (key) {
            "preset" -> Schema.presetColors[v]?.forEach { (k, c) -> set(k, c) }
            "language" -> if (!fromSystem) applyLocale()
            "gateway" -> Gateway.sync()
            "shareBadge" -> Security.updateBadge()
            "showPointer" -> if (v != "true") Pointer.hideAll()
        }
        return true
    }

    /** The system per-app language picker wins: mirror it into our setting without re-applying. */
    fun syncFromSystem() {
        val cur = AppCompatDelegate.getApplicationLocales()
        val l = if (cur.isEmpty) "system" else cur[0]?.language ?: "system"
        val v = if (l == "ar" || l == "en" || l == "de") l else "system"
        set("language", v, fromSystem = true)
    }

    fun applyLocale() {
        val tag = str("language")
        val list = if (tag == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(list)
    }

    fun resetAll() {
        for (f in Schema.fields) set(f.key, Schema.default(f))
    }

    fun toJson(): JSONObject = JSONObject().also { o -> Schema.fields.forEach { o.put(it.key, str(it.key)) } }

    /** Applies the keys present in [o]; unknown keys and invalid values are ignored. Returns the number applied. */
    fun applyJson(o: JSONObject): Int {
        var n = 0
        for (k in o.keys()) {
            if (set(k, o.opt(k)?.toString() ?: continue)) n++
        }
        return n
    }

    /** JSON description of the schema for the browser control page. */
    fun schemaJson(): String {
        val arr = org.json.JSONArray()
        for (f in Schema.fields) {
            val o = JSONObject()
            o.put("key", f.key)
            o.put("group", triJson(f.group))
            Schema.sectionOf(f).let { o.put("section", it.id); o.put("sectionTitle", triJson(it.title)) }
            o.put("label", triJson(f.label))
            when (f) {
                is FInt -> { o.put("type", "int"); o.put("min", f.min); o.put("max", f.max); o.put("step", f.step); o.put("unit", f.unit) }
                is FBool -> o.put("type", "bool")
                is FColor -> o.put("type", "color")
                is FText -> o.put("type", "text")
                is FChoice -> {
                    o.put("type", "choice")
                    val opts = org.json.JSONArray()
                    f.options.forEach { (k, t) -> opts.put(JSONObject().put("value", k).put("label", triJson(t))) }
                    o.put("options", opts)
                }
            }
            arr.put(o)
        }
        return arr.toString()
    }

    private fun triJson(t: Tri) = JSONObject().put("ar", t.ar).put("en", t.en).put("de", t.de)
}
