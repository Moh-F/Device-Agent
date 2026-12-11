// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.media.MediaDrm
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mohdev.deviceagent.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.max

/**
 * Per-device app licence, the system of the shared dashboard (Moh-F/FA-IPTV, dashboard/src/license.js), app id
 * "device-agent". The same rules and the same signing key as FA IPTV:
 * - the device is known by SHA-256 of its Widevine device id (same after a reinstall and on most devices after a
 *   factory reset), with ANDROID_ID as fallback the server can match, so the trial cannot be restarted and a paid
 *   licence comes back by itself. FA-XXXX-XXXX = first 8 characters of that hash (the number in the panel).
 * - the server answers with an Ed25519-signed token, checked with BuildConfig.LIC_PUB: changing the stored answer or
 *   copying it to another device does not work. Works without internet until `off`.
 * - no public key, or the system switched off for this app in the panel = everything allowed, nothing is ever locked.
 * Without a licence the agent itself keeps running and shows the state; the control page, the API, the live view and
 * remote help (which goes through the same local server) answer "licence needed" instead (LanServer).
 */
object License {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var state by mutableStateOf(LicState("unknown", true, 0, false))
        private set
    var payload by mutableStateOf<LicPayload?>(null)
        private set
    var fp = ""; private set
    private var alt: String? = null
    val pubId: String get() = LicRules.pubId(fp)
    val enabled: Boolean get() = BuildConfig.LIC_PUB.isNotBlank()
    private lateinit var sp: android.content.SharedPreferences
    private lateinit var app: Context

    /** Widevine id (hardware), else ANDROID_ID (per signing key; survives reinstalls), else a random one kept here. */
    @SuppressLint("HardwareIds")
    private fun fingerprint(ctx: Context) {
        val wv = runCatching {
            val drm = MediaDrm(UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"))   // Widevine
            try { drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID) } finally { if (Build.VERSION.SDK_INT >= 28) drm.close() else @Suppress("DEPRECATION") drm.release() }
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.joinToString("") { "%02x".format(it) }
        val aid = runCatching { android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID) }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" }   // a known shared id of old emulators / ROMs
        val rnd = sp.getString("rnd", null) ?: UUID.randomUUID().toString().also { sp.edit().putString("rnd", it).apply() }
        val main = wv?.let { "wv:$it" } ?: aid?.let { "aid:$it" } ?: "rnd:$rnd"
        fp = LicRules.hashId(main)
        alt = if (wv != null && aid != null) LicRules.hashId("aid:$aid") else null
    }

    private fun refresh(): LicState {
        val tok = sp.getString("tok", null)
        val p = LicRules.verify(tok, fp, BuildConfig.LIC_PUB)
        payload = p
        // a stored answer that does not verify (changed by hand, another device's) means "check now"
        val s = if (p == null && tok != null) LicState("needcheck", false, 0, true)
        else LicRules.decide(p, System.currentTimeMillis(), sp.getLong("seen", 0), sp.getLong("first", 0))
        if (s != state) state = s
        return s
    }

    /** May the agent be used from outside (control page, API, live view, remote help)? Checked on every request. */
    fun allowed(): Boolean = !enabled || !::sp.isInitialized || refresh().allowed

    fun init(ctx: Context) {
        app = ctx.applicationContext
        sp = ctx.getSharedPreferences("lic", Context.MODE_PRIVATE)
        if (sp.getLong("first", 0) == 0L) sp.edit().putLong("first", System.currentTimeMillis()).apply()
        runCatching { fingerprint(ctx) }.onFailure { AppLog.w("lic", "fingerprint: ${it.message}") }
        refresh()
        start()
    }

    /** At start and then hourly when due (default once a day, the server can change it). */
    private fun start() {
        if (!enabled || BuildConfig.DASH_URL.isBlank()) return
        scope.launch {
            delay(5_000)
            while (true) {
                val at = sp.getLong("at", 0)
                if (at == 0L || System.currentTimeMillis() - at > sp.getLong("every", LicRules.DAY) || state.st == "needcheck" || state.st == "unknown")
                    runCatching { call("/v1/lic/check", JSONObject()) }.onFailure { AppLog.d("lic", "check: ${it.message}") }
                delay(3_600_000)
            }
        }
    }

    private fun platform(): String {
        val c = app.resources.configuration
        val tv = (c.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        return if (tv) "android-tv" else if (c.smallestScreenWidthDp >= 600) "tablet" else "phone"
    }

    private fun call(path: String, extra: JSONObject): LicState {
        val body = extra.put("app", LicRules.APP).put("fp", fp).put("platform", platform())
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}".take(60)).put("ver", BuildConfig.VERSION_NAME)
        alt?.let { body.put("alt", it) }
        val (code, text) = runCatching {
            val c = URL(BuildConfig.DASH_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 10_000; c.doOutput = true; c.requestMethod = "POST"
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val rc = c.responseCode
                rc to ((if (rc in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
            } finally { c.disconnect() }
        }.getOrElse { throw LicError("net") }
        val o = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        if (code !in 200..299) throw LicError(o.optString("error", "net"), o.optInt("limit"))
        if (path == "/v1/lic/request") return state
        val tok = o.optString("token")
        val p = LicRules.verify(tok, fp, BuildConfig.LIC_PUB) ?: throw LicError("sign")
        sp.edit().putString("tok", tok).putLong("seen", max(sp.getLong("seen", 0), p.iat)).putLong("at", System.currentTimeMillis())
            .putLong("every", o.optLong("refreshHours", 24).coerceAtLeast(1) * 3_600_000L).apply()
        AppLog.i("lic", "state ${p.st}")
        return refresh()
    }

    suspend fun check() = withContext(Dispatchers.IO) { call("/v1/lic/check", JSONObject()) }
    suspend fun redeem(code: String) = withContext(Dispatchers.IO) { call("/v1/lic/redeem", JSONObject().put("code", code)) }
    suspend fun transfer(key: String) = withContext(Dispatchers.IO) { call("/v1/lic/transfer", JSONObject().put("key", key)) }
    suspend fun request(kind: String) = withContext(Dispatchers.IO) { call("/v1/lic/request", JSONObject().put("kind", kind)) }

    /** For the control page and the central panel: GET /api/license (always answers, also without a licence). */
    fun json(): JSONObject {
        allowed()
        val s = state
        return JSONObject().put("enabled", enabled).put("state", if (enabled) s.st else "off").put("allowed", !enabled || s.allowed)
            .put("days", s.days).put("device", pubId).put("exp", payload?.exp ?: 0)
    }
}
