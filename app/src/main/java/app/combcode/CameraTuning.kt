package app.combcode

import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.util.Log
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.PreviewView
import java.util.concurrent.TimeUnit


/** Safe defaults + bounds for the live tuner. Optional remote JSON (cached, validated, clamped) may only move numbers inside the bounds. */
object TuneConfig {
    const val URL = "https://raw.githubusercontent.com/avishorwork-wq/comb-code-android/main/tuning.json"
    // name -> (default, min, max)
    private val spec = mapOf(
        "satGlare" to Triple(0.06f, 0.01f, 0.30f), "meanBright" to Triple(205f, 150f, 250f), "meanDark" to Triple(70f, 20f, 120f),
        "evMs" to Triple(450f, 150f, 1500f), "focusMs" to Triple(1800f, 600f, 5000f), "blurMin" to Triple(6f, 1f, 40f),
        "zoomInFrac" to Triple(0.2f, 0.08f, 0.4f), "zoomOutFrac" to Triple(0.75f, 0.5f, 0.95f), "zoomMax" to Triple(4f, 1f, 6f))
    private val v = HashMap<String, Float>().apply { spec.forEach { (k, t) -> put(k, t.first) } }
    fun get(k: String) = v[k] ?: spec[k]!!.first
    /** Lowest app versionCode allowed to run. Raised in tuning.json only for critical updates; 0 (or missing) never blocks. */
    val minVersion = androidx.compose.runtime.mutableIntStateOf(0)
    fun apply(json: String): Int {
        var n = 0
        try { val o = org.json.JSONObject(json); if (o.has("minVersionCode")) { minVersion.intValue = o.optInt("minVersionCode", 0).coerceAtLeast(0); n++ }; for ((k, t) in spec) if (o.has(k)) { val d = o.optDouble(k, Double.NaN); if (!d.isNaN()) { v[k] = d.toFloat().coerceIn(t.second, t.third); n++ } } } catch (_: Throwable) {}
        return n
    }
    /** Load cached config now, refresh from the network in the background (never blocks, never throws). */
    fun init(ctx: android.content.Context) {
        val sp = ctx.getSharedPreferences("tune", 0)
        sp.getString("remote", null)?.let { apply(it) }
        Thread {
            try {
                val c = java.net.URL(URL).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 4000; c.readTimeout = 4000
                if (c.responseCode == 200) { val t = c.inputStream.bufferedReader().readText().take(4000); if (apply(t) > 0) sp.edit().putString("remote", t).apply(); Log.i("CAM", "remote tuning applied") }
            } catch (_: Throwable) {}
        }.start()
    }
}


/** Per-frame scene stats (brightness, saturated share, sharpness) of the code area. Pure, cheap, runs off the decode path. */
object FrameStats {
    class S(val mean: Float, val sat: Float, val blur: Float)
    fun measure(bmp: Bitmap, box: FloatArray?): S? {
        val w = bmp.width; val h = bmp.height
        var x0 = (w * 0.3f).toInt(); var y0 = (h * 0.3f).toInt(); var x1 = (w * 0.7f).toInt(); var y1 = (h * 0.7f).toInt()
        if (box != null && box[4] > 0f) { x0 = box[0].toInt(); y0 = box[1].toInt(); x1 = (box[0] + box[2]).toInt(); y1 = (box[1] + box[3]).toInt() }
        x0 = x0.coerceIn(0, w - 2); y0 = y0.coerceIn(0, h - 2); x1 = x1.coerceIn(x0 + 1, w - 1); y1 = y1.coerceIn(y0 + 1, h - 1)
        val st = maxOf(1, minOf(x1 - x0, y1 - y0) / 48)
        var sum = 0L; var n = 0; var sat = 0
        var gs = 0L; var gn = 0; var mn = 255; var mxl = 0
        var y = y0
        while (y < y1) { var x = x0; var prev = -1; while (x < x1) { val p = bmp.getPixel(x, y); val l = (((p shr 16) and 255) * 54 + ((p shr 8) and 255) * 183 + (p and 255) * 19) shr 8; sum += l; n++; if (l >= 250) sat++; if (prev >= 0) { gs += Math.abs(l - prev); gn++ }; prev = l; if (l < mn) mn = l; if (l > mxl) mxl = l; x += st }; y += st }
        if (n == 0) return null
        val contrast = (mxl - mn).coerceAtLeast(1)
        return S(sum.toFloat() / n, sat.toFloat() / n, if (gn > 0) (gs.toFloat() / gn) * 100f / contrast else 0f)
    }
}

/** Live camera tuning driven by the analysis frames: exposure (de-glare), focus on the code, zoom assist, stabilization and sharpening. */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
class CamTuner(private val cam: Camera, private val pv: PreviewView) {
    private val evRange = cam.cameraInfo.exposureState.exposureCompensationRange
    private var base = 0
    private var tDark = 0L
    /** true when the scene stays dark and the torch is off: the UI pulses the torch button (no pop-up). */
    val lowLight = androidx.compose.runtime.mutableStateOf(false)
    private var blurEma = -1f; private var wasRead = false
    private var off = 0
    private var applied = 0
    private var tEv = 0L; private var tFocus = 0L; private var tZoom = 0L; private var tSeen = System.currentTimeMillis(); private var tCycle = 0L

    init {
        base = 0   // every scan starts fresh; exposure adapts live from frames, nothing scene-dependent is remembered
        try {
            val ci = Camera2CameraInfo.from(cam.cameraInfo)
            val b = CaptureRequestOptions.Builder()
            val ois = ci.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            if (ois != null && ois.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) b.setCaptureRequestOption(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
            val edge = ci.getCameraCharacteristic(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
            if (edge != null && edge.contains(CameraMetadata.EDGE_MODE_HIGH_QUALITY)) b.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_HIGH_QUALITY)
            Camera2CameraControl.from(cam.cameraControl).addCaptureRequestOptions(b.build())
            Log.i("CAM", "init ois=${ois?.toList()} edge=${edge?.toList()} evRange=$evRange zoomMax=${cam.cameraInfo.zoomState.value?.maxZoomRatio}")
        } catch (e: Throwable) { Log.i("CAM", "init failed ${e.message}") }
    }

    private fun setEv(idx: Int) {
        val v = idx.coerceIn(evRange.lower, evRange.upper)
        if (v != applied) { applied = v; cam.cameraControl.setExposureCompensationIndex(v); Log.i("CAM", "ev=$v") }
    }

    fun focusAt(vx: Float, vy: Float) {
        pv.post {
            try {
                val pt = pv.meteringPointFactory.createPoint(vx, vy, 0.12f)
                cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB)
                    .setAutoCancelDuration(2, TimeUnit.SECONDS).build())
            } catch (_: Throwable) {}
        }
    }

    fun onFrame(bmp: Bitmap, box: FloatArray?, read: Boolean) {
        val now = System.currentTimeMillis()
        val st0 = FrameStats.measure(bmp, box) ?: return
        val mean = st0.mean; val satF = st0.sat; val blur = st0.blur
        blurEma = if (blurEma < 0) blur else blurEma * 0.7f + blur * 0.3f
        wasRead = read
        // torch suggestion: dark for 2.5 s, no read, torch off
        if (mean < TuneConfig.get("meanDark") && !read && cam.cameraInfo.torchState.value == androidx.camera.core.TorchState.OFF) { if (tDark == 0L) tDark = now; lowLight.value = now - tDark > 2500 } else { tDark = 0L; lowLight.value = false }
        if (box != null) tSeen = now

        // exposure: pull down on glare or blown highlights, lift when the code is dark
        if (now - tEv > TuneConfig.get("evMs")) {
            tEv = now
            if (!read) { if (satF > TuneConfig.get("satGlare") || mean > TuneConfig.get("meanBright")) base-- else if (mean < TuneConfig.get("meanDark") && satF < 0.01f) base++ }
            base = base.coerceIn(evRange.lower, evRange.upper)
        }
        // bracket exposure while a tracked code will not read
        if (box != null && !read) { if (now - tCycle > 900) { tCycle = now; off = when (off) { 0 -> -1; -1 -> 1; else -> 0 } } } else off = 0
        setEv(base + off)

        // keep focus and metering on the code
        if (box != null && !read && box[4] > 0f && now - tFocus > (if (blurEma < TuneConfig.get("blurMin")) TuneConfig.get("focusMs") / 3 else TuneConfig.get("focusMs")).toLong()) {
            tFocus = now
            val sc = maxOf(pv.width / box[4], pv.height / box[5])
            val ox = (pv.width - box[4] * sc) / 2; val oy = (pv.height - box[5] * sc) / 2
            focusAt((box[0] + box[2] / 2) * sc + ox, (box[1] + box[3] / 2) * sc + oy)
        }

        // zoom assist: small code zooms in, huge code or no code eases back
        val zs = cam.cameraInfo.zoomState.value
        if (zs != null && now - tZoom > 400) {
            val cur = zs.zoomRatio; val mx = minOf(zs.maxZoomRatio, TuneConfig.get("zoomMax"))
            if (box != null && !read && box[4] > 0f) {
                val frac = maxOf(box[2] / box[4], box[3] / box[5])
                if (frac < TuneConfig.get("zoomInFrac") && cur < mx) { tZoom = now; cam.cameraControl.setZoomRatio(minOf(cur * 1.3f, mx)); Log.i("CAM", "zoom in ${cur * 1.3f}") }
                else if (frac > TuneConfig.get("zoomOutFrac") && cur > 1f) { tZoom = now; cam.cameraControl.setZoomRatio(maxOf(cur * 0.85f, 1f)) }
            } else if (box == null && now - tSeen > 4000 && cur > 1.02f) { tZoom = now; cam.cameraControl.setZoomRatio(maxOf(cur * 0.8f, 1f)) }
        }
    }
}
