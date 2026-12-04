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
    private lateinit var web: WebView
    private var frame: ByteArray = ByteArray(0)
    private val ids = AtomicInteger()
    private val pending = HashMap<Int, (Result) -> Unit>()
    private val started = HashMap<Int, Long>()
    private val gates = HashMap<Int, (FloatArray?) -> Unit>()
    @Volatile var ready = false
    @Volatile var onBox: ((FloatArray?) -> Unit)? = null

    private val loader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx)).build()

    init { build() }

    private fun build() {
        web = WebView(ctx).apply {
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
                    v.evaluateJavascript("typeof AsyncPrismReader") { r -> if (r?.contains("object") == true) { ready = true } }
                }
            }
            loadUrl("https://appassets.androidplatform.net/assets/engine.html")
        }
        parent.addView(web)
    }

    /** Hard cancel: the reader's script cannot be interrupted from outside (it blocks its own thread), so drop the whole engine and start a fresh one. Pending frames fail at once. */
    fun restart() {
        ready = false
        val old = web
        val cbs = synchronized(pending) { val c = pending.values.toList(); pending.clear(); c }
        synchronized(gates) { gates.clear() }
        build()
        main.post { parent.removeView(old); old.destroy(); cbs.forEach { it(Result(false, "Read stopped: engine restarted", 0)) } }
    }

    private inner class Bridge {
        @JavascriptInterface fun box(fw: Int, fh: Int, sx: Int, sy: Int, bw: Int, bh: Int) {
            val b = if (bw > 0 && bh > 0) floatArrayOf(sx.toFloat(), sy.toFloat(), bw.toFloat(), bh.toFloat(), fw.toFloat(), fh.toFloat()) else null
            main.post { onBox?.invoke(b) }
        }
        @JavascriptInterface fun gate(id: Int, fw: Int, fh: Int, sx: Int, sy: Int, bw: Int, bh: Int, ms: Int) {
            val b = if (bw > 0 && bh > 0) floatArrayOf(sx.toFloat(), sy.toFloat(), bw.toFloat(), bh.toFloat(), fw.toFloat(), fh.toFloat()) else null
            val cb = synchronized(gates) { gates.remove(id) }
            main.post { onBox?.invoke(b); cb?.invoke(b) }
        }
        @JavascriptInterface fun done(id: Int, json: String, ok: Boolean) {
            val t0 = started.remove(id) ?: 0L
            val cb = synchronized(pending) { pending.remove(id) }
            val r = Result(ok, json, System.currentTimeMillis() - t0)
            main.post { cb?.invoke(r) }
        }
    }

    /** One frame in flight at a time is the caller's job. Bitmap must be ARGB_8888. */
    fun decode(bmp: Bitmap, maxMs: Long = 0L, cb: (Result) -> Unit) {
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
          const res=await AsyncPrismReader.read(img);
          Android.done($id,JSON.stringify(res,(k,v)=>(v instanceof Uint8Array||v instanceof Uint8ClampedArray)?Array.from(v):v),true);
        }catch(e){Android.done($id,String(e&&e.message||e),false)}})()"""
        main.post { web.evaluateJavascript(js, null) }
        // watchdog: a frame that does not read within maxMs is stopped inside the reader, so the next frame is never stuck behind it
        if (maxMs > 0) main.postDelayed({ if (synchronized(pending) { pending.containsKey(id) }) { restart(); Log.i("ENGINE", "slow frame $id cancelled by restart") } }, maxMs)
    }

    fun evalDebug(js: String, cb: (String) -> Unit) { main.post { web.evaluateJavascript(js) { cb(it ?: "null") } } }

    /** Cheap gate before decode: the locator finds the code area (about 20 ms) or says there is none. */
    fun locateGate(bmp: Bitmap, cb: (FloatArray?) -> Unit) {
        val buf = ByteBuffer.allocate(bmp.byteCount)
        bmp.copyPixelsToBuffer(buf)
        val w = bmp.width; val h = bmp.height
        val id = ids.incrementAndGet()
        synchronized(gates) { gates[id] = cb }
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

    fun destroy() { web.destroy() }
}
