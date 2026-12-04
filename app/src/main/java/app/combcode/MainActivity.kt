package app.combcode

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import android.util.Size
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        enableEdgeToEdge(); super.onCreate(b)
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { sv ->
            sv.animate().alpha(0f).scaleX(1.25f).scaleY(1.25f).setDuration(450).withEndAction { sv.remove() }.start()
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF111111))) { App() } }
    }
}


private fun decodedText(json: String): String? = try {
    val o = org.json.JSONObject(json)
    val arr = o.optJSONArray("bytes")
    if (arr != null) {
        val b = ByteArray(arr.length()) { arr.getInt(it).toByte() }
        String(b, Charsets.UTF_8)
    } else o.optString("text").ifEmpty { null }
} catch (e: Exception) { null }

private val Accent = Color(0xFF7CF5C0)
private val Card = Color(0xFA0E0E10)

@Composable
fun App() {
    var tab by remember { mutableStateOf(0) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appAlpha by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, androidx.compose.animation.core.tween(500), label = "in")
    val appScale by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0.94f, androidx.compose.animation.core.spring(0.75f, 200f), label = "sc")
    val pillX by androidx.compose.animation.core.animateDpAsState(if (tab == 0) 0.dp else 116.dp, androidx.compose.animation.core.spring(0.7f, 420f), label = "pill")
    Box(Modifier.fillMaxSize().background(Color.Black).graphicsLayer { alpha = appAlpha; scaleX = appScale; scaleY = appScale }) {
        ScanScreen()
        androidx.compose.animation.AnimatedVisibility(
            visible = tab == 1, modifier = Modifier.fillMaxSize(),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(210, delayMillis = 90)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(300, delayMillis = 60, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialScale = 0.92f),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150)) + androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(150), targetScale = 0.96f)
        ) { Box(Modifier.fillMaxSize().background(Color.Black)) { CreateScreen() } }
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp)
                .clip(RoundedCornerShape(50)).background(Color(0xE6161616)).padding(6.dp)
        ) {
            Box(Modifier.offset(x = pillX).width(112.dp).height(48.dp).clip(RoundedCornerShape(50)).background(Color.White))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Scan", "Create").forEachIndexed { i, l ->
                    val sel = tab == i
                    val tc by androidx.compose.animation.animateColorAsState(if (sel) Color.Black else Color(0xFFBBBBBB), androidx.compose.animation.core.tween(250), label = "tc")
                    Box(
                        Modifier.width(112.dp).height(48.dp).clip(RoundedCornerShape(50))
                            .clickable { if (!sel) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); tab = i } },
                        contentAlignment = Alignment.Center
                    ) { Text(l, color = tc, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
@Composable
fun ScanScreen() {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Camera permission needed", color = Color.White) }
        return
    }
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf("Point at a Comb Code") }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) { val e = (ctx as? android.app.Activity)?.intent?.getStringExtra("demo_result"); if (e != null) { kotlinx.coroutines.delay(2500); result = e } } }
    var box by remember { mutableStateOf<FloatArray?>(null) }
    var boxAt by remember { mutableStateOf(0L) }
    LaunchedEffect(boxAt) { kotlinx.coroutines.delay(700); if (System.currentTimeMillis() - boxAt >= 650) box = null }
    val engineRef = remember { arrayOfNulls<ReaderEngine>(1) }
    val camRef = remember { arrayOfNulls<androidx.camera.core.Camera>(1) }
    var torch by remember { mutableStateOf(false) }
    val busy = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    DisposableEffect(Unit) { onDispose { engineRef[0]?.destroy(); engineRef[0] = null } }
    Box(Modifier.fillMaxSize()) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            val root = android.widget.FrameLayout(c)
            val pv = PreviewView(c).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE; scaleType = PreviewView.ScaleType.FILL_CENTER }
            root.addView(pv, android.widget.FrameLayout.LayoutParams(-1, -1))
            val engine = ReaderEngine(c, root); engineRef[0] = engine
            engine.onBox = { b -> if (b != null) { box = b; boxAt = System.currentTimeMillis() } }
            val fut = ProcessCameraProvider.getInstance(c)
            fut.addListener({
                val p = fut.get()
                fun opts(b: androidx.camera.camera2.interop.Camera2Interop.Extender<*>) {
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE, android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE, android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE_ON)
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE, android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE_AUTO)
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE, android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE_FAST)
                }
                val pb = Preview.Builder(); opts(androidx.camera.camera2.interop.Camera2Interop.Extender(pb))
                val prev = pb.build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                val ab = ImageAnalysis.Builder(); opts(androidx.camera.camera2.interop.Camera2Interop.Extender(ab))
                val ana = ab
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .build()
                ana.setAnalyzer(ContextCompat.getMainExecutor(c).let { java.util.concurrent.Executors.newSingleThreadExecutor() }) { img ->
                    if (!engine.ready || !busy.compareAndSet(false, true)) { img.close(); return@setAnalyzer }
                    val rot = img.imageInfo.rotationDegrees
                    var bmp = img.toBitmap(); img.close()
                    if (rot != 0) { val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }; bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, false) }
                    engine.decode(bmp) { r ->
                        busy.set(false)
                        if (r.ok) { result = r.json.take(400); status = "Read in ${r.ms} ms" } else status = "Searching... (${r.json.take(40)})"
                    }
                }
                p.unbindAll()
                val cam = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, prev, ana)
                camRef[0] = cam
                pv.setOnTouchListener { v, ev ->
                    if (ev.action == android.view.MotionEvent.ACTION_UP) {
                        val pt = pv.meteringPointFactory.createPoint(ev.x, ev.y)
                        cam.cameraControl.startFocusAndMetering(androidx.camera.core.FocusMeteringAction.Builder(pt,
                            androidx.camera.core.FocusMeteringAction.FLAG_AF or androidx.camera.core.FocusMeteringAction.FLAG_AE or androidx.camera.core.FocusMeteringAction.FLAG_AWB)
                            .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS).build())
                        v.performClick()
                    }
                    true
                }
            }, ContextCompat.getMainExecutor(c))
            root
        })
        Reticle(locked = result != null, box = box)
        if (camRef[0]?.cameraInfo?.hasFlashUnit() != false) Box(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).clip(RoundedCornerShape(50))
                .background(if (torch) Color.White else Color(0x99000000))
                .clickable { torch = !torch; camRef[0]?.cameraControl?.enableTorch(torch) }.padding(horizontal = 16.dp, vertical = 10.dp)
        ) { Text("Light", color = if (torch) Color.Black else Color.White, fontWeight = FontWeight.Medium) }
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val txt = result?.let { decodedText(it) ?: it }
        LaunchedEffect(result) { if (result != null) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) }
        androidx.compose.animation.AnimatedVisibility(
            visible = txt != null, modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.spring(0.8f, 380f)) { it } + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut()
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp).padding(bottom = 84.dp).clip(RoundedCornerShape(28.dp)).background(Card).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(28.dp)).padding(22.dp)) {
                Text("COMB CODE", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(6.dp))
                Text(txt ?: "", color = Color.White, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, maxLines = 6)
                Spacer(Modifier.height(18.dp))
                val c = LocalContext.current
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Copy") { (c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Comb Code", txt)) }
                    PillButton("Share") {
                        val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, txt) }
                        c.startActivity(android.content.Intent.createChooser(i, null))
                    }
                    if (txt?.startsWith("http") == true) PillButton("Open") { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(txt))) }
                    PillButton("Rescan") { result = null; status = "Point at a Comb Code" }
                }
            }
        }
        if (txt == null) Text(status, color = Color.White.copy(alpha = .85f), fontSize = 15.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

@Composable
fun PillButton(label: String, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF2E2E32)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp)) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
fun Reticle(locked: Boolean, box: FloatArray?) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "r")
    val pulse by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1400), androidx.compose.animation.core.RepeatMode.Reverse), label = "p")
    val sp = androidx.compose.animation.core.spring<Float>(0.8f, 380f)
    var vw by remember { mutableStateOf(0f) }; var vh by remember { mutableStateOf(0f) }
    // target rect in view pixels
    var tl = 0f; var tt = 0f; var tr = 0f; var tb = 0f
    if (vw > 0f) {
        if (box != null) {
            val fw = box[4]; val fh = box[5]; val sc = maxOf(vw / fw, vh / fh)
            val ox = (vw - fw * sc) / 2; val oy = (vh - fh * sc) / 2
            val pad = 0.667f // bbox is the code plus a 25% margin on each side
            val cx = (box[0] + box[2] / 2) * sc + ox; val cy = (box[1] + box[3] / 2) * sc + oy
            val hw = box[2] * sc * pad / 2; val hh = box[3] * sc * pad / 2 * 1.0f
            val half = maxOf(hw, hh) * 1.12f
            val m = 40f; val hf = minOf(half, minOf(vw, vh) / 2 - m)
            val ccx = cx.coerceIn(m + hf, vw - m - hf); val ccy = cy.coerceIn(m + hf, vh - m - hf)
            tl = ccx - hf; tr = ccx + hf; tt = ccy - hf; tb = ccy + hf
        } else {
            val side = minOf(vw, vh) * 0.68f
            tl = (vw - side) / 2; tt = (vh - side) / 2 - vh * 0.04f; tr = tl + side; tb = tt + side
        }
    }
    val l by androidx.compose.animation.core.animateFloatAsState(tl, sp, label = "l")
    val tp by androidx.compose.animation.core.animateFloatAsState(tt, sp, label = "t")
    val rt by androidx.compose.animation.core.animateFloatAsState(tr, sp, label = "rr")
    val bt by androidx.compose.animation.core.animateFloatAsState(tb, sp, label = "b")
    val tracked = box != null
    val col by androidx.compose.animation.animateColorAsState(if (locked) Accent else if (tracked) Color.White else Color.White.copy(alpha = 0.55f + 0.35f * pulse), androidx.compose.animation.core.tween(200), label = "c")
    Canvas(Modifier.fillMaxSize().onSizeChanged { vw = it.width.toFloat(); vh = it.height.toFloat() }) {
        val sw = 5.dp.toPx()
        val st = androidx.compose.ui.graphics.drawscope.Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val side = minOf(rt - l, bt - tp)
        val len = side * 0.2f
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            val p = androidx.compose.ui.graphics.Path().apply { moveTo(x, y + dy * len); lineTo(x, y); lineTo(x + dx * len, y) }
            drawPath(p, col, style = st)
        }
        if (rt > l) { corner(l, tp, 1f, 1f); corner(rt, tp, -1f, 1f); corner(l, bt, 1f, -1f); corner(rt, bt, -1f, -1f) }
    }
}

@Composable
fun CreateScreen() {
    var text by remember { mutableStateOf("https://getcombcode.github.io/") }
    var ecc by remember { mutableStateOf(1) }
    var color by remember { mutableStateOf(true) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text, ecc, color) {
        val r = Native.encode(text.toByteArray(Charsets.UTF_8), -1, ecc, if (color) 0 else 1, 12)
        if (r == null) { bmp = null; err = Native.lastError() } else {
            err = null
            val w = r[0]; val h = r[1]
            bmp = Bitmap.createBitmap(r, 2, w, w, h, Bitmap.Config.ARGB_8888)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp)) {
        Text("Create", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Text or link") }, shape = RoundedCornerShape(16.dp))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(color, { color = true }, label = { Text("Color") })
            FilterChip(!color, { color = false }, label = { Text("Black & white") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("10%", "20%", "30%", "40%").forEachIndexed { i, l -> FilterChip(ecc == i, { ecc = i }, label = { Text(l) }) }
        }
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            val b = bmp
            if (b != null) {
                val img = b.asImageBitmap()
                Canvas(Modifier.fillMaxSize().padding(16.dp)) {
                    val s = minOf(size.width / img.width, size.height / img.height)
                    val w = img.width * s; val h = img.height * s
                    drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.None)
                }
            } else Text(err ?: "…", color = Color.Black)
        }
        Spacer(Modifier.height(14.dp))
        Text("Point any Comb Code scanner at this", color = Color(0xFF9A9AA0), fontSize = 14.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.weight(1f))
    }
}
