package app.combcode

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.geometry.Size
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

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent { MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF111111))) { App() } }
    }
}

@Composable
fun App() {
    var tab by remember { mutableStateOf(0) }
    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0B0B0B)) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { }, label = { Text("Scan", fontSize = 15.sp) })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { }, label = { Text("Create", fontSize = 15.sp) })
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Crossfade(tab, label = "tab") { if (it == 0) ScanScreen() else CreateScreen() }
        }
    }
}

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
    val engineRef = remember { arrayOfNulls<ReaderEngine>(1) }
    val busy = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    DisposableEffect(Unit) { onDispose { engineRef[0]?.destroy(); engineRef[0] = null } }
    Box(Modifier.fillMaxSize()) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            val root = android.widget.FrameLayout(c)
            val pv = PreviewView(c).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE; scaleType = PreviewView.ScaleType.FILL_CENTER }
            root.addView(pv, android.widget.FrameLayout.LayoutParams(-1, -1))
            val engine = ReaderEngine(c, root); engineRef[0] = engine
            val fut = ProcessCameraProvider.getInstance(c)
            fut.addListener({
                val p = fut.get()
                val prev = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                val ana = ImageAnalysis.Builder()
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
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, prev, ana)
            }, ContextCompat.getMainExecutor(c))
            root
        })
        Column(Modifier.align(Alignment.BottomCenter).padding(24.dp)) {
            Text(status, color = Color.White)
            result?.let { Text(it, color = Color.White, fontSize = 13.sp) }
        }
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
    Column(Modifier.fillMaxSize().padding(20.dp)) {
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
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White), contentAlignment = Alignment.Center) {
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
    }
}
