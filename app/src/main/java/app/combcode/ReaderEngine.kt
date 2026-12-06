package app.combcode

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.util.Log
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/** Invisible compute engine: the current Comb reader running in Chrome's V8 (JIT, WASM, workers).
 *  It never shows anything. The UI and camera are fully native. */
@SuppressLint("SetJavaScriptEnabled")
class ReaderEngine(private val ctx: Context, private val parent: ViewGroup) {
    data class Result(val ok: Boolean, val json: String, val ms: Long)

    private val main = Handler(Looper.getMainLooper())
    private class Slot(val web: WebView) { @Volatile var ready = false }
    private lateinit var slot: Slot
    private var spare: Slot? = null
    private val web: WebView get() = slot.web
    private var frame: ByteArray = ByteArray(0)
    private val ids = AtomicInteger()
    private val pending = HashMap<Int, (Result) -> Unit>()
    private val started = HashMap<Int, Long>()
    private val gates = HashMap<Int, (FloatArray?) -> Unit>()
    private val trackCbs = HashMap<Int, (FloatArray?, Boolean) -> Unit>()
    private val multi = HashMap<Int, (List<FloatArray>) -> Unit>()
    val ready: Boolean get() = ::slot.isInitialized && slot.ready
    @Volatile var onBox: ((FloatArray?) -> Unit)? = null

    private val loader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx)).build()

    init { slot = build() }

    private fun build(): Slot {
        val holder = arrayOfNulls<Slot>(1)
        val w = WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(1, 1)
            alpha = 0f
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            addJavascriptInterface(Bridge(), "Android")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                    val p = r.url.path ?: ""
                    if (p == "/assets/frame.bin") {
                        val f = frame
                        return WebResourceResponse("application/octet-stream", null, 200, "OK",
                            mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store"), ByteArrayInputStream(f))
                    }
                    val resp = loader.shouldInterceptRequest(r.url)
                    if (resp != null && resp.statusCode == 404) return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    return resp
                }
                override fun onPageFinished(v: WebView, url: String) {
                    v.evaluateJavascript("typeof AsyncPrismReader") { r -> if (r?.contains("object") == true) {
                        holder[0]?.ready = true
                        v.evaluateJavascript("try{PrismBoundedWorker.warm()}catch(e){}", null)
                        if (holder[0] === slot && spare == null) main.postDelayed({ if (spare == null && holder[0] === slot) spare = build() }, 1500)   // warm spare for instant failover
                    } }
                }
            }
            loadUrl("https://appassets.androidplatform.net/assets/engine.html")
        }
        parent.addView(w)
        return Slot(w).also { holder[0] = it }
    }

    /** Hard cancel: the reader's script cannot be interrupted from outside (it blocks its own thread), so drop the whole engine and start a fresh one. Pending frames fail at once. */
    fun restart() {
        val old = slot
        val cbs = synchronized(pending) { val c = pending.values.toList(); pending.clear(); c }
        synchronized(gates) { gates.clear() }
        synchronized(multi) { multi.clear() }
        synchronized(trackCbs) { trackCbs.clear() }
        val sp = spare; spare = null
        slot = if (sp != null && sp.ready) sp else build()   // the warm spare takes over at once; otherwise a fresh engine (about 1.2 s)
        Log.i("ENGINE", "restart, spare used=${sp != null && sp.ready}")
        main.post { parent.removeView(old.web); old.web.destroy(); cbs.forEach { it(Result(false, "Read stopped: engine restarted", 0)) } }
        main.postDelayed({ if (spare == null && slot.ready) spare = build() }, 800)
    }

    private inner class Bridge {
        @JavascriptInterface fun box(fw: Int, fh: Int, sx: Int, sy: Int, bw: Int, bh: Int) {
            val b = if (bw > 0 && bh > 0) floatArrayOf(sx.toFloat(), sy.toFloat(), bw.toFloat(), bh.toFloat(), fw.toFloat(), fh.toFloat()) else null
            main.post { onBox?.invoke(b) }
        }
        @JavascriptInterface fun tracked(id: Int, json: String) {
            val cb = synchronized(trackCbs) { trackCbs.remove(id) }
            var q: FloatArray? = null; var lost = false
            try { val o = org.json.JSONObject(json); lost = o.optInt("lost") == 1; trackJsMs = o.optInt("ms"); trackScore = o.optDouble("score", 0.0); val a = o.optJSONArray("q"); if (a != null && a.length() == 4) q = FloatArray(8).also { for (i in 0..3) { val p = a.getJSONArray(i); it[2 * i] = p.getDouble(0).toFloat(); it[2 * i + 1] = p.getDouble(1).toFloat() } } } catch (e: Exception) { }
            main.post { cb?.invoke(q, lost) }
        }
        @JavascriptInterface fun gates(id: Int, json: String) {
            val list = ArrayList<FloatArray>()
            try { val a = org.json.JSONArray(json); for (i in 0 until a.length()) { val o = a.getJSONObject(i); list.add(floatArrayOf(o.getInt("sx").toFloat(), o.getInt("sy").toFloat(), o.getInt("w").toFloat(), o.getInt("h").toFloat())) } } catch (e: Exception) { }
            val cb = synchronized(multi) { multi.remove(id) }
            main.post { cb?.invoke(list) }
        }
        @JavascriptInterface fun gate(id: Int, fw: Int, fh: Int, sx: Int, sy: Int, bw: Int, bh: Int, ms: Int) {
            val b = if (bw > 0 && bh > 0) floatArrayOf(sx.toFloat(), sy.toFloat(), bw.toFloat(), bh.toFloat(), fw.toFloat(), fh.toFloat()) else null
            val cb = synchronized(gates) { gates.remove(id) }
            main.post { if (gateNotify.remove(id)) onBox?.invoke(b); cb?.invoke(b) }
        }
        @JavascriptInterface fun done(id: Int, json: String, ok: Boolean) {
            val t0 = started.remove(id) ?: 0L
            val cb = synchronized(pending) { pending.remove(id) }
            val r = Result(ok, json, System.currentTimeMillis() - t0)
            main.post { cb?.invoke(r) }
        }
    }

    /** One frame in flight at a time is the caller's job. Bitmap must be ARGB_8888. */
    fun decode(bmp: Bitmap, maxMs: Long = 0L, cb: (Result) -> Unit) = decodeJs(bmp, maxMs, "read", cb)

    /** Gallery still: same single-flight read, but the reader falls back to tight crops inside the largest bright region when the full frame does not lock. */
    private val gateNotify = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Int, Boolean>())

    /**
     * A photo is searched in two steps: the locator finds the code area on the whole picture, then that area is cut out,
     * enlarged until each cell has enough pixels, and read on its own. A photo with no usable area is read whole, as before.
     */
    fun decodePhoto(bmp: Bitmap, totalMs: Long, cb: (Result) -> Unit) {
        locateMulti(bmp) { boxes -> readCrops(bmp, boxes, 0, totalMs, cb) }
    }

    /** Tries each located area in turn (a first one with the full crop budget, later ones with a shorter one), then the whole photo. */
    private fun readCrops(bmp: Bitmap, boxes: List<FloatArray>, at: Int, totalMs: Long, cb: (Result) -> Unit) {
        if (at >= boxes.size) { decodeStill(bmp, totalMs, cb); return }
        val b = boxes[at]
        val m = maxOf(b[2], b[3]) * 0.2f
        val x0 = maxOf(0, (b[0] - m).toInt()); val y0 = maxOf(0, (b[1] - m).toInt())
        val x1 = minOf(bmp.width, (b[0] + b[2] + m).toInt()); val y1 = minOf(bmp.height, (b[1] + b[3] + m).toInt())
        val cw = x1 - x0; val ch = y1 - y0
        if (cw < 16 || ch < 16) { readCrops(bmp, boxes, at + 1, totalMs, cb); return }
        var crop = Bitmap.createBitmap(bmp, x0, y0, cw, ch)
        val k = (CROP_MIN_SIDE.toFloat() / maxOf(cw, ch)).coerceIn(1f, 4f)
        if (k > 1f) crop = Bitmap.createScaledBitmap(crop, Math.round(cw * k), Math.round(ch * k), true)
        decodeStill(crop, minOf(if (at == 0) CROP_MS else CROP_NEXT_MS, totalMs)) { r ->
            if (r.ok) {
                val j = try { org.json.JSONObject(r.json) } catch (e: Exception) { null }
                val q = j?.optJSONArray("quad")
                if (q != null) for (i in 0 until q.length()) { val p = q.getJSONArray(i); p.put(0, x0 + p.getDouble(0) / k); p.put(1, y0 + p.getDouble(1) / k) }
                cb(Result(true, j?.toString() ?: r.json, r.ms))
            } else readCrops(bmp, boxes, at + 1, totalMs, cb)
        }
    }

    /** Starts following a code that was just read: the quad and header of the read result. */
    fun trackStart(json: String) {
        wholeFrame = false
        lastQuad = try { val a = org.json.JSONObject(json).getJSONArray("quad"); FloatArray(8) { a.getJSONArray(it / 2).getDouble(it % 2).toFloat() } } catch (e: Exception) { null }
        main.post { web.evaluateJavascript("try{PrismTrack.start($json)}catch(e){}", null) }
    }
    fun trackStop() { lastQuad = null; main.post { web.evaluateJavascript("try{PrismTrack.stop()}catch(e){}", null) } }

    private var lastQuad: FloatArray? = null
    @Volatile private var wholeFrame = false
    @Volatile private var trackScore = 1.0
    /** Engine time of the last tracking step in ms, for tests. */
    @Volatile var trackJsMs = 0

    /** One tracking step on a camera frame while a result card is up: re-fits the four corners from the last quad (rotation and tilt included), re-finds the code if the fit is lost. Only the area around the last outline is sent to the engine; the whole frame is used again after a miss. Calls back with the new quad (8 coords) or null, and whether the code is lost. */
    fun track(bmp: Bitmap, cb: (FloatArray?, Boolean) -> Unit) {
        val lq = if (wholeFrame) null else lastQuad
        var ox = 0; var oy = 0; var src = bmp
        if (lq != null) {
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (i in 0..3) { x0 = minOf(x0, lq[2 * i]); x1 = maxOf(x1, lq[2 * i]); y0 = minOf(y0, lq[2 * i + 1]); y1 = maxOf(y1, lq[2 * i + 1]) }
            val m = TRACK_MARGIN * maxOf(x1 - x0, y1 - y0)
            val cx0 = maxOf(0, (x0 - m).toInt()); val cy0 = maxOf(0, (y0 - m).toInt())
            val cx1 = minOf(bmp.width, (x1 + m).toInt() + 1); val cy1 = minOf(bmp.height, (y1 + m).toInt() + 1)
            if (cx1 - cx0 >= 64 && cy1 - cy0 >= 64 && (cx1 - cx0) * (cy1 - cy0) < bmp.width * bmp.height * 3 / 4) {
                ox = cx0; oy = cy0; src = Bitmap.createBitmap(bmp, cx0, cy0, cx1 - cx0, cy1 - cy0)
            }
        }
        val buf = ByteBuffer.allocate(src.byteCount)
        src.copyPixelsToBuffer(buf)
        val w = src.width; val h = src.height
        val id = ids.incrementAndGet()
        synchronized(trackCbs) { trackCbs[id] = { q, lost ->
            if (q != null) lastQuad = q
            wholeFrame = lost || q == null || trackScore < TRACK_OK
            cb(q, lost)
        } }
        frame = buf.array()
        val js = """(async()=>{try{
          const r=await fetch('/assets/frame.bin?i=$id');const b=new Uint8ClampedArray(await r.arrayBuffer());
          const t=performance.now();const o=PrismTrack.step(new ImageData(b,$w,$h),$ox,$oy)||{q:null,lost:0};o.ms=Math.round(performance.now()-t);Android.tracked($id,JSON.stringify(o))
        }catch(e){Android.tracked($id,'{}')}})()"""
        main.post { web.evaluateJavascript(js, null) }
    }

    /** Candidate code areas at three block sizes (a big code is wider than the finest block grid can see). */
    private fun locateMulti(bmp: Bitmap, cb: (List<FloatArray>) -> Unit) {
        val buf = ByteBuffer.allocate(bmp.byteCount)
        bmp.copyPixelsToBuffer(buf)
        val w = bmp.width; val h = bmp.height
        val id = ids.incrementAndGet()
        synchronized(multi) { multi[id] = cb }
        frame = buf.array()
        val js = """(async()=>{try{
          const r=await fetch('/assets/frame.bin?i=$id');const b=new Uint8ClampedArray(await r.arrayBuffer());
          Android.gates($id,JSON.stringify(PrismRoi.boxes(new ImageData(b,$w,$h))))
        }catch(e){Android.gates($id,'[]')}})()"""
        main.post { web.evaluateJavascript(js, null) }
    }

    fun decodeStill(bmp: Bitmap, maxMs: Long = 0L, cb: (Result) -> Unit) = decodeJs(bmp, maxMs, "readStill", cb)

    private fun decodeJs(bmp: Bitmap, maxMs: Long, reader: String, cb: (Result) -> Unit) {
        val buf = ByteBuffer.allocate(bmp.byteCount)
        bmp.copyPixelsToBuffer(buf)
        val w = bmp.width; val h = bmp.height
        val id = ids.incrementAndGet()
        synchronized(pending) { pending[id] = cb }
        started[id] = System.currentTimeMillis()
        frame = buf.array()
        val js = """(async()=>{try{
          const r=await fetch('/assets/frame.bin?i=$id');const b=new Uint8ClampedArray(await r.arrayBuffer());
          const img=new ImageData(b,$w,$h);
          let res=null;
          try{globalThis.PrismFastDeadline=performance.now()+${minOf(if (maxMs > 0) maxMs else 2000L, 2000L)};res=Prism.readImage(img)}catch(e){res=null}finally{globalThis.PrismFastDeadline=1/0}
          if(!res)res=await AsyncPrismReader.$reader(img);
          Android.done($id,JSON.stringify(res,(k,v)=>(v instanceof Uint8Array||v instanceof Uint8ClampedArray)?Array.from(v):v),true);
        }catch(e){Android.done($id,String(e&&e.message||e),false)}})()"""
        main.postDelayed({ web.evaluateJavascript(js, null) }, maxOf(0L, settleUntil - System.currentTimeMillis()))   // after an abort the reader needs its short unwind first
        // watchdog: a frame that does not read within maxMs is stopped inside the reader, so the next frame is never stuck behind it
        if (maxMs > 0) main.postDelayed({
            if (synchronized(pending) { pending.containsKey(id) }) {
                abort(); Log.i("ENGINE", "slow frame $id aborted")
                // the reader normally answers within a few ms of the abort; only if it stays silent is the whole engine replaced
                main.postDelayed({ if (synchronized(pending) { pending.containsKey(id) }) { restart(); Log.i("ENGINE", "frame $id: abort not answered, engine restarted") } }, 400)
            }
        }, maxMs)
    }

    /** Stops the read in flight without replacing the engine: ends the reader's worker and trips its time cap so every further attempt of this frame fails at once. The reader's read-state flags are cleared 120 ms later (the aborted attempt has unwound by then) and a fresh worker is warmed. */
    @Volatile private var settleUntil = 0L
    fun abort() {
        settleUntil = System.currentTimeMillis() + 150
        main.post { web.evaluateJavascript("if(window.__overallCap147){window.__overallCap147=1;try{PrismBoundedWorker.stop()}catch(e){}};setTimeout(function(){window.__overallCap147=0;window.__reentry=false;try{PrismBoundedWorker.warm()}catch(e){}},120)", null) }
    }

    fun evalDebug(js: String, cb: (String) -> Unit) { main.post { web.evaluateJavascript(js) { cb(it ?: "null") } } }

    /** Cheap gate before decode: the locator finds the code area (about 20 ms) or says there is none. */
    fun locateGate(bmp: Bitmap, notify: Boolean = true, cb: (FloatArray?) -> Unit) {
        val buf = ByteBuffer.allocate(bmp.byteCount)
        bmp.copyPixelsToBuffer(buf)
        val w = bmp.width; val h = bmp.height
        val id = ids.incrementAndGet()
        synchronized(gates) { gates[id] = cb }
        if (notify) gateNotify.add(id)
        frame = buf.array()
        val js = """(async()=>{try{
          const t=performance.now();const r=await fetch('/assets/frame.bin?i=$id');const b=new Uint8ClampedArray(await r.arrayBuffer());
          const bb=PrismRoi.bbox(new ImageData(b,$w,$h));const ms=Math.round(performance.now()-t);
          if(bb)Android.gate($id,$w,$h,bb.sx,bb.sy,bb.w,bb.h,ms);else Android.gate($id,$w,$h,0,0,0,0,ms)
        }catch(e){Android.gate($id,$w,$h,0,0,0,0,0)}})()"""
        main.post { web.evaluateJavascript(js, null) }
    }

    /** Separate from decode so the parity-gated read path is untouched. App-only, called when no read is in flight. */
    fun locate(bmp: Bitmap) {
        val buf = ByteBuffer.allocate(bmp.byteCount)
        bmp.copyPixelsToBuffer(buf)
        val w = bmp.width; val h = bmp.height
        val id = ids.incrementAndGet()
        frame = buf.array()
        val js = """(async()=>{try{
          const r=await fetch('/assets/frame.bin?i=$id');const b=new Uint8ClampedArray(await r.arrayBuffer());
          const bb=PrismRoi.bbox(new ImageData(b,$w,$h));if(bb)Android.box($w,$h,bb.sx,bb.sy,bb.w,bb.h);else Android.box($w,$h,0,0,0,0)
        }catch(e){}})()"""
        main.post { web.evaluateJavascript(js, null) }
    }

    fun destroy() { web.destroy(); spare?.web?.destroy(); spare = null }

    private companion object { const val TRACK_MARGIN = 0.5f; const val TRACK_OK = 0.45; const val CROP_MIN_SIDE = 900; const val CROP_MS = 3000L; const val CROP_NEXT_MS = 1500L }
}
