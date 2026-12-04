// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.core

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mohdev.deviceagent.ProjectionActivity
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingDeque

/**
 * Live screen: MediaProjection -> VirtualDisplay -> H.264 encoder -> every connected viewer.
 * Works without ADB (needs the user's "Start now" once; Android 7-9 offers "don't show again").
 * The projection and virtual display stay alive; the encoder only runs while somebody watches.
 */
object ScreenStream {
    enum class State { OFF, WAITING_CONSENT, READY, STREAMING }

    var state by mutableStateOf(State.OFF)
        private set
    var lastError by mutableStateOf("")
        private set

    /** One viewer. Frames are dropped up to the next key frame when the network is too slow. */
    class Viewer(val onSync: () -> Unit = {}) {
        val queue = LinkedBlockingDeque<ByteArray>()
        @Volatile var needKey = true
        @Volatile var closed = false

        fun offer(frame: ByteArray, key: Boolean) {
            if (closed) return
            if (needKey && !key) return
            // live, not smooth: never let more than ~0.2 s queue up for one viewer; drop to the next key frame instead
            if (queue.size > 6) { queue.clear(); needKey = true; if (!key) { requestKeyFrame(); return } }
            needKey = false
            queue.offer(frame)
        }
    }

    private val viewers = CopyOnWriteArrayList<Viewer>()
    private lateinit var app: Context
    private var consentCode = 0
    private var consentData: Intent? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var codec: MediaCodec? = null
    private var config: ByteArray? = null
    private var lastPts = 0L
    private val main = Handler(Looper.getMainLooper())
    @Volatile var consentRequestedAt = 0L
        private set

    var width = 0; private set
    var height = 0; private set
    var realW = 0; private set
    var realH = 0; private set

    /** Called by AgentService before using the projection (foreground service type mediaProjection on Android 10+). */
    var promote: () -> Unit = {}

    fun init(ctx: Context) { app = ctx.applicationContext }

    fun hasConsent() = projection != null || consentData != null

    /** Opens the system "Start recording / casting?" dialog (with AccessibilityService we can confirm it remotely). */
    fun requestConsent() {
        consentRequestedAt = System.currentTimeMillis()
        state = State.WAITING_CONSENT
        runCatching { app.startActivity(Intent(app, ProjectionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { lastError = it.toString(); AppLog.e("screen", "cannot open consent dialog", it) }
    }

    fun onConsent(code: Int, data: Intent?) {
        if (data == null) { state = State.OFF; lastError = "denied"; AppLog.w("screen", "consent denied"); return }
        consentCode = code; consentData = data
        AppLog.i("screen", "consent granted")
        main.post { runCatching { ensureProjection() }.onFailure { lastError = it.toString(); AppLog.e("screen", "start failed", it) } }
    }

    private fun metrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") val d = (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        d.getRealMetrics(dm)
        return dm
    }

    /** Max long side per quality setting; aligned to 16 for picky hardware encoders. */
    private fun size(longSide: Int): Pair<Int, Int> {
        val dm = metrics(); realW = dm.widthPixels; realH = dm.heightPixels
        val k = minOf(1f, longSide.toFloat() / maxOf(realW, realH))
        fun a(v: Float) = maxOf(16, (v.toInt() / 16) * 16)
        return a(realW * k) to a(realH * k)
    }

    @Synchronized
    private fun ensureProjection() {
        if (projection != null) return
        val data = consentData ?: throw IllegalStateException("no consent")
        promote()
        val mpm = app.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(consentCode, data) ?: throw IllegalStateException("projection refused")
        consentData = null   // Android 14+: one token = one projection
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { AppLog.i("screen", "projection stopped by the system"); main.post { release() } }
        }, main)
        projection = p
        val (w, h) = size(longSide())
        width = w; height = h
        display = p.createVirtualDisplay("agent-screen", w, h, metrics().densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null)
        state = State.READY
        AppLog.i("screen", "projection ready ${w}x$h (screen ${realW}x$realH)")
        if (viewers.isNotEmpty()) startEncoder()
    }

    private fun longSide() = when (Settings.str("streamQuality")) { "low" -> 854; "high" -> 1920; else -> 1280 }
    private fun bitrate() = when (Settings.str("streamQuality")) { "low" -> 1_200_000; "high" -> 6_000_000; else -> 3_000_000 }

    @Synchronized
    private fun startEncoder() {
        if (codec != null || display == null) return
        val (w, h) = size(longSide())
        width = w; height = h
        fun format(hints: Boolean) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate())
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 200_000)   // static screens still send frames
            if (hints) {
                // low latency: real-time priority, no B-frames, no encoder look-ahead
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LATENCY, 1)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
                setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel31)
            }
        }
        val c = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also { it.configure(format(true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
        } catch (e: Exception) {   // some encoders reject profile/level hints
            AppLog.w("screen", "encoder hints rejected: $e")
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also { it.configure(format(false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
        }
        val surface: Surface = c.createInputSurface()
        c.start()
        display?.resize(w, h, metrics().densityDpi)
        display?.surface = surface
        codec = c
        config = null
        state = State.STREAMING
        AppLog.i("screen", "encoder started ${w}x$h @${bitrate() / 1000} kbit/s")
        Thread({ drain(c, surface) }, "encoder").apply { isDaemon = true }.start()
    }

    private fun drain(c: MediaCodec, surface: Surface) {
        val info = MediaCodec.BufferInfo()
        try {
            while (codec === c) {
                val i = c.dequeueOutputBuffer(info, 100_000)
                if (i < 0) continue
                val buf = c.getOutputBuffer(i)
                if (buf != null && info.size > 0) {
                    val b = ByteArray(info.size)
                    buf.position(info.offset); buf.get(b)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        config = b
                    } else {
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        val dur = if (lastPts == 0L) 33 else ((info.presentationTimeUs - lastPts) / 1000).coerceIn(1, 1000)
                        lastPts = info.presentationTimeUs
                        val payload = if (key) (config ?: ByteArray(0)) + b else b
                        val frame = frameMessage(key, dur.toInt(), payload)
                        for (v in viewers) v.offer(frame, key)
                    }
                }
                c.releaseOutputBuffer(i, false)
            }
        } catch (e: Exception) {
            if (codec === c) AppLog.e("screen", "encoder failed", e)
        } finally {
            runCatching { surface.release() }
        }
    }

    /** Binary message: [1 = key frame | 2 = delta][u32 duration ms][H.264 Annex-B access unit]. */
    fun frameMessage(key: Boolean, durMs: Int, data: ByteArray): ByteArray {
        val m = ByteArray(5 + data.size)
        m[0] = if (key) 1 else 2
        m[1] = (durMs shr 24).toByte(); m[2] = (durMs shr 16).toByte(); m[3] = (durMs shr 8).toByte(); m[4] = durMs.toByte()
        System.arraycopy(data, 0, m, 5, data.size)
        return m
    }

    @Synchronized
    private fun stopEncoder() {
        val c = codec ?: return
        codec = null
        display?.surface = null
        runCatching { c.stop() }; runCatching { c.release() }
        if (projection != null) state = State.READY
        AppLog.i("screen", "encoder stopped")
    }

    fun requestKeyFrame() {
        runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    }

    /** A viewer joins: starts the encoder (or asks for consent) and forces a key frame. */
    fun join(v: Viewer): State {
        viewers += v
        main.post {
            runCatching {
                when {
                    projection != null -> { startEncoder(); requestKeyFrame() }
                    consentData != null -> ensureProjection()
                    state != State.WAITING_CONSENT || System.currentTimeMillis() - consentRequestedAt > 20_000 -> requestConsent()
                }
            }.onFailure { lastError = it.toString(); AppLog.e("screen", "join failed", it) }
        }
        return state
    }

    fun leave(v: Viewer) {
        v.closed = true
        viewers -= v
        if (viewers.isEmpty()) main.postDelayed({ if (viewers.isEmpty()) stopEncoder() }, 5_000)
    }

    /** Quality changed: restart the encoder with the new size and bit rate. */
    fun restart() = main.post { if (codec != null) { stopEncoder(); startEncoder() } }

    @Synchronized
    fun release() {
        stopEncoder()
        runCatching { display?.release() }; display = null
        runCatching { projection?.stop() }; projection = null
        state = State.OFF
    }

    fun viewerCount() = viewers.size
}
