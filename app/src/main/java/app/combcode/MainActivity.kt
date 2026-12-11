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
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.aspectRatio

/** Logo on the Fold cover screen while scanning. Every path fails silently: a device
 *  without a live presentation display simply never shows it, and nothing here may
 *  crash or touch the inner-screen app. Untested on a real Fold. */
private object CoverLogo {
    private var pres: android.app.Presentation? = null
    private var dm: android.hardware.display.DisplayManager? = null
    private var ctx: android.content.Context? = null
    var active = false
        set(v) { field = v; sync() }
    private val listener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) { sync() }
        override fun onDisplayRemoved(id: Int) { sync() }
        override fun onDisplayChanged(id: Int) {}
    }
    fun attach(a: android.app.Activity) {
        try {
            ctx = a.applicationContext
            dm = a.getSystemService(android.content.Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
            dm?.registerDisplayListener(listener, null)
        } catch (e: Exception) { }
    }
    private fun sync() {
        try {
            val d = dm ?: return
            val ds = d.getDisplays(android.hardware.display.DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            if (active && ds.isNotEmpty() && pres == null) {
                val c = ctx ?: return
                val p = android.app.Presentation(c, ds[0])
                val night = (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                val ll = android.widget.LinearLayout(c)
                ll.orientation = android.widget.LinearLayout.VERTICAL
                ll.gravity = android.view.Gravity.CENTER
                ll.setBackgroundColor(if (night) android.graphics.Color.rgb(18, 18, 18) else android.graphics.Color.WHITE)
                val iv = android.widget.ImageView(c)
                iv.setImageResource(if (night) R.drawable.ic_fg_dark else R.drawable.ic_fg)
                iv.adjustViewBounds = true
                iv.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                val m = (48 * c.resources.displayMetrics.density).toInt()
                val ilp = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT)
                ilp.setMargins(m, 0, m, 0)
                ll.addView(iv, ilp)
                val tv = android.widget.TextView(c)
                tv.text = "Comb Code"
                tv.textSize = 34f
                tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
                tv.setTextColor(if (night) android.graphics.Color.WHITE else android.graphics.Color.rgb(27, 27, 27))
                tv.gravity = android.view.Gravity.CENTER
                val tlp = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT)
                tlp.setMargins(m, m / 3, m, 0)
                ll.addView(tv, tlp)
                p.setContentView(ll)
                p.show()
                pres = p
            } else if ((!active || ds.isEmpty()) && pres != null) {
                try { pres?.dismiss() } catch (e: Exception) { }
                pres = null
            }
        } catch (e: Exception) { pres = null }
    }
}

class MainActivity : ComponentActivity() {
    private val updater by lazy { com.google.android.play.core.appupdate.AppUpdateManagerFactory.create(this) }
    private val updateLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) { }

    /** Asks Play whether this install is behind and how urgent the release is. The update screen is ours; Play's flow runs only when its button is tapped. Silent when offline or Play does not answer. */
    private fun checkForUpdate() {
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) return
        try {
            updater.appUpdateInfo.addOnSuccessListener { info ->
                val pending = info.updateAvailability() == com.google.android.play.core.install.model.UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                val newer = info.updateAvailability() == com.google.android.play.core.install.model.UpdateAvailability.UPDATE_AVAILABLE
                UpdateGate.start = {
                    var started = false
                    if (info.isUpdateTypeAllowed(com.google.android.play.core.install.model.AppUpdateType.IMMEDIATE)) try {
                        updater.startUpdateFlowForResult(info, updateLauncher, com.google.android.play.core.appupdate.AppUpdateOptions.newBuilder(com.google.android.play.core.install.model.AppUpdateType.IMMEDIATE).build()); started = true
                    } catch (_: Throwable) {}
                    if (!started) openPlayListing(this)
                }
                UpdateGate.critical.value = info.updatePriority() >= 5
                UpdateGate.behind.value = pending || newer
            }.addOnFailureListener { }
        } catch (_: Throwable) {}
    }

    override fun onResume() { super.onResume(); checkForUpdate() }

    override fun onCreate(b: Bundle?) {
        enableEdgeToEdge(); super.onCreate(b); TuneConfig.init(applicationContext); CoverLogo.attach(this)
        if (intent.getBooleanExtra("pin_widget", false) && (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) try { android.appwidget.AppWidgetManager.getInstance(this).requestPinAppWidget(android.content.ComponentName(this, app.combcode.widget.CellWidget::class.java), null, null) } catch (_: Throwable) {}
        if (intent.getStringExtra("demo_notify") != null && (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) app.combcode.widget.TapActivity.post(this)
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { sv ->
            sv.animate().alpha(0f).scaleX(1.25f).scaleY(1.25f).setDuration(450).withEndAction { sv.remove() }.start()
        }
        setContent {
            val dbg = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val forced = if (dbg) intent.getStringExtra("demo_theme") else null
            val dark = when (forced) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
            val pal = animatedPal(if (dark) DarkPal else LightPal)
            CompositionLocalProvider(LocalPal provides pal) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme(background = Color.Black, surface = Color(0xFF111111)) else lightColorScheme(background = LightPal.bg, surface = Color.White)) { App() }
            }
        }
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

val Accent = Color(0xFF7CF5C0)
/** Muted blue that replaces the mint on filled buttons in light mode. */
val LightAccent = Color(0xFFB9CCF6)
private val Card = Color(0xFA0E0E10)

private fun decodedBytes(json: String): ByteArray? = try {
    val arr = org.json.JSONObject(json).optJSONArray("bytes")
    if (arr != null) ByteArray(arr.length()) { arr.getInt(it).toByte() } else null
} catch (e: Exception) { null }

/** Per-frame decode budgets, so a frame with no code never holds the stream for long. A read in progress is aborted at its budget (the engine stays; only the reader's worker is replaced).
 *  STEADY: a code was boxed in the last 400 ms, keep the full budget. BOXED: the locator boxed something (could be a code or texture). BLIND: the locator found nothing. */
object ScanPolicy {
    const val FULL_BUDGET_MS = 6000L
    const val STILL_BUDGET_MS = 9000L
    const val BOXED_BUDGET_MS = 2500L
    const val BLIND_BUDGET_MS = 1000L
    /** Lattice score (LatticeGate): below LATTICE_REJECT there is no code structure in the frame, reject at once; below LATTICE_MID the frame gets only a short read budget. */
    const val LATTICE_REJECT = 3.0f
    const val LATTICE_MID = 4.5f
    const val MID_BUDGET_MS = 1000L
    /** steady: a code was boxed in the last 400 ms. boxed: the locator gave a box for this frame. */
    fun budget(steady: Boolean, boxed: Boolean): Long = if (steady) FULL_BUDGET_MS else if (boxed) BOXED_BUDGET_MS else BLIND_BUDGET_MS
}

private val HexCols = listOf(Color(0xFF2F5BFF), Color(0xFFF5C518), Color(0xFF00B8D9), Color(0xFF2EB55F), Color(0xFFF77F00), Color(0xFF1D1D1F))

private fun hexPath(cx: Float, cy: Float, r: Float): androidx.compose.ui.graphics.Path = androidx.compose.ui.graphics.Path().apply {
    for (k in 0..5) { val a = Math.toRadians((60 * k - 90).toDouble()); val x = cx + r * Math.cos(a).toFloat(); val y = cy + r * Math.sin(a).toFloat(); if (k == 0) moveTo(x, y) else lineTo(x, y) }
    close()
}

/** Whether Play says this install is behind, and whether the release is marked critical (in-app update priority 5). */
object UpdateGate {
    val behind = mutableStateOf(false)
    val critical = mutableStateOf(false)
    var start: () -> Unit = {}
}

fun openPlayListing(ctx: android.content.Context) {
    val id = ctx.packageName
    try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$id")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (_: Throwable) { try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$id")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {} }
}

/** Optional picture above the text: drop update_art.png into res/drawable-nodpi to show it. Nothing is shown without it. */
@Composable
fun UpdateArt(modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dark = LocalPal.current.bg.luminance() < 0.5f
    val id = remember(dark) { ctx.resources.getIdentifier(if (dark) "update_art_dark" else "update_art", "drawable", ctx.packageName) }
    // The dark picture has the logo on a larger transparent canvas (logo ~59% of the width, light one ~99%), so draw it larger inside the same box to match the light size.
    if (id != 0) Box(modifier, contentAlignment = Alignment.Center) { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(id), null, if (dark) Modifier.requiredSize(355.dp) else Modifier.fillMaxSize()) }
}

/** Pill button whose background is a seamless honeycomb in the logo colours; the label sits on a white chip. */
@Composable
fun HexButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val dark = LocalPal.current.bg.luminance() < 0.5f
    val cols = remember(dark) { HexCols.map { if (dark) androidx.compose.ui.graphics.lerp(it, Color.White, 0.55f) else androidx.compose.ui.graphics.lerp(it, Color.Black, 0.45f) } }
    val pressColor = if (dark) Color.Black else Color.White
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(140), label = "press")
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }.shadow(10.dp, RoundedCornerShape(50), clip = false, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f)).height(52.dp).clip(RoundedCornerShape(50)).clickable(interactionSource = interactionSource, indication = androidx.compose.material.ripple.rememberRipple(bounded = true, color = pressColor), onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = 12.dp.toPx(); val w = Math.sqrt(3.0).toFloat() * r
            var row = 0; var y = -r
            while (y < size.height + 2 * r) {
                var x = if (row % 2 == 1) -w / 2 else -w; var i = 0
                while (x < size.width + w) { drawPath(hexPath(x, y, r + 0.15f), cols[(i + row * 2) % 6]); x += w; i++ }
                y += 1.5f * r; row++
            }
        }
        if (dark) Canvas(Modifier.matchParentSize()) {
            val h = size.height; val sw = 1.5.dp.toPx()
            for (i in 0 until 12) {
                val a = 0.13f * (1f - i / 12f) * (1f - i / 12f)
                val inset = i * sw + sw / 2; val oy = i * 0.3.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = a), topLeft = androidx.compose.ui.geometry.Offset(inset, inset + oy),
                    size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, h - 2 * inset),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(maxOf(0f, h / 2 - inset)), style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
            }
        }
        var fs by remember(label) { mutableStateOf(22f) }
        Text(label, color = if (dark) Color.Black else Color.White, fontSize = fs.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false,
            modifier = Modifier.padding(horizontal = 16.dp), onTextLayout = { if (it.hasVisualOverflow && fs > 13f) fs -= 1f })
    }
}

/** Full-screen stop shown when the app is older than the version marked as required. One button to the Play listing. */
@Composable
fun UpdateRequiredScreen() {
    val P = LocalPal.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().background(P.bg).statusBarsPadding().navigationBarsPadding().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (ctx.resources.getIdentifier("update_art", "drawable", ctx.packageName) != 0) { UpdateArt(Modifier.size(210.dp)); Spacer(Modifier.height(26.dp)) }
        Text("Update needed", color = P.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text("This version of Comb Code is out of date. Update to keep scanning and creating codes.", color = P.sub, fontSize = 16.sp, lineHeight = 22.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        HexButton("Update on Play Store", Modifier.fillMaxWidth()) { if (UpdateGate.behind.value) UpdateGate.start() else openPlayListing(ctx) }
    }
}

@Composable
fun App() {
    var tab by remember { mutableStateOf(0) }
    androidx.activity.compose.BackHandler(enabled = tab == 1) { tab = 0 }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appAlpha by animateFloatAsState(if (shown) 1f else 0f, tween(520, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "in")
    val appScale by animateFloatAsState(if (shown) 1f else 0.96f, tween(620, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "sc")
    val p by animateFloatAsState(if (tab == 1) 1f else 0f, tween(300, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)), label = "page")
    val pillX = 120.dp * p
    val P = LocalPal.current
    val view0 = androidx.compose.ui.platform.LocalView.current
    val ctxU = androidx.compose.ui.platform.LocalContext.current
    val myVersion = remember { try { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(ctxU.packageManager.getPackageInfo(ctxU.packageName, 0)).toInt() } catch (_: Throwable) { Int.MAX_VALUE } }
    LaunchedEffect(Unit) { if ((ctxU.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) (ctxU as? android.app.Activity)?.intent?.getIntExtra("demo_min", -1)?.takeIf { it >= 0 }?.let { TuneConfig.minVersion.intValue = it } }
    LaunchedEffect(Unit) { if ((ctxU.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) (ctxU as? android.app.Activity)?.intent?.getStringExtra("demo_behind")?.let { UpdateGate.behind.value = true; UpdateGate.critical.value = it == "critical" } }
    var softDismissed by remember { mutableStateOf(false) }
    val critical = TuneConfig.minVersion.intValue > myVersion || (UpdateGate.behind.value && UpdateGate.critical.value)
    val mustUpdate = critical || (UpdateGate.behind.value && !softDismissed)
    androidx.activity.compose.BackHandler(enabled = mustUpdate) { if (!critical) softDismissed = true }
    SideEffect { (view0.context as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view0).isAppearanceLightStatusBars = (tab == 1 && !P.dark) } }
    Box(Modifier.fillMaxSize().background(P.bg).graphicsLayer { alpha = appAlpha; scaleX = appScale; scaleY = appScale }) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - p / 0.35f).coerceIn(0f, 1f) }) { if (!mustUpdate) ScanScreen() }
        if (p > 0.001f) Box(Modifier.fillMaxSize().graphicsLayer { val a = ((p - 0.3f) / 0.7f).coerceIn(0f, 1f); alpha = a; val s = 0.94f + 0.06f * a; scaleX = s; scaleY = s }.background(P.bg)) { CreateScreen() }
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp)
                .clip(RoundedCornerShape(50)).background(P.pillBg).border(1.dp, P.border, RoundedCornerShape(50)).padding(5.dp)
        ) {
            Box(Modifier.offset(x = pillX).width(116.dp).height(46.dp).clip(RoundedCornerShape(50)).background(P.pillThumb))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Scan", "Create").forEachIndexed { i, l ->
                    val sel = tab == i
                    val tc by animateColorAsState(if (sel) P.pillSel else P.pillOff, tween(260), label = "tc")
                    Box(
                        Modifier.width(116.dp).height(46.dp).clip(RoundedCornerShape(50)).testTag(if (i == 0) "nav_scan" else "nav_create")
                            .clickable { if (!sel) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); tab = i } },
                        contentAlignment = Alignment.Center
                    ) { Text(l, color = tc, fontSize = 16.sp, letterSpacing = 0.2.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        if (mustUpdate) UpdateRequiredScreen()
    }
}

@Composable
fun PillButton(label: String, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val P = LocalPal.current
    val primaryBg = if (P.dark) Accent else LightAccent
    Box(modifier.clip(RoundedCornerShape(50)).background(if (primary) primaryBg else P.btn).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (primary) Color(0xFF101828) else P.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

object DemoKey {
    val priv = ByteArray(32) { (it * 7 + 11).toByte() }
    val pub: ByteArray by lazy { Secure.p256Keygen(priv) }
    const val PW = "demo1234"
    var own: Pair<ByteArray, ByteArray>? = null
    fun payload(text: String, kind: String?): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        return when (kind) {
            "own" -> Secure.seal(raw, "", "pbkdf2", own!!.first, own!!.second)
            "signed", "unknown" -> Secure.seal(raw, "", "pbkdf2", priv, pub)
            "locked" -> Secure.seal(raw, PW, "argon2id", null, null)
            "locked_signed" -> Secure.seal(raw, PW, "argon2id", priv, pub)
            "tampered" -> Secure.seal(raw, "", "pbkdf2", priv, pub).also { it[6] = (it[6].toInt() xor 1).toByte() }
            else -> raw
        }
    }
}

private fun buildFeed(text: String, withCode: Boolean, kind: String? = null): Bitmap {
    val w = 1080; val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF2A3440.toInt(), 0xFF3A3E46.toInt(), 0xFF22262C.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = null
    val rnd = java.util.Random(7)
    for (i in 0 until 14) { paint.color = android.graphics.Color.argb(26 + rnd.nextInt(30), 255, 255, 255); c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 50f + rnd.nextFloat() * 130f, paint) }
    if (withCode) {
        val r = Native.encode(DemoKey.payload(text, kind), -1, 1, 0, 12)
        if (r != null) {
            val cw = r[0]; val ch = r[1]
            val px = IntArray(cw * ch) { r[2 + it] or 0xFF000000.toInt() }
            val code = Bitmap.createBitmap(px, cw, ch, Bitmap.Config.ARGB_8888)
            val pad = 28f
            val sheet = Bitmap.createBitmap(cw + 56, ch + 56, Bitmap.Config.ARGB_8888)
            val sc = android.graphics.Canvas(sheet); sc.drawColor(android.graphics.Color.WHITE); sc.drawBitmap(code, pad, pad, null)
            val src = floatArrayOf(0f, 0f, sheet.width.toFloat(), 0f, sheet.width.toFloat(), sheet.height.toFloat(), 0f, sheet.height.toFloat())
            val s = 640f / sheet.width
            val cx = 540f; val cy = 720f; val hw = sheet.width * s / 2; val hh = sheet.height * s / 2
            val dst = floatArrayOf(cx - hw + 20, cy - hh - 10, cx + hw - 5, cy - hh + 22, cx + hw + 14, cy + hh + 6, cx - hw - 12, cy + hh - 18)
            val m = android.graphics.Matrix(); m.setPolyToPoly(src, 0, dst, 0, 4)
            paint.color = android.graphics.Color.WHITE; paint.alpha = 255
            paint.isFilterBitmap = true
            c.drawBitmap(sheet, m, paint)
        }
    }
    return bmp
}

@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
@Composable
fun ScanScreen() {
    val ctx = LocalContext.current
    val debuggable = ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    val extras = (ctx as? android.app.Activity)?.intent
    val demoFeed: String? = if (debuggable) extras?.getStringExtra("demo_feed") else null
    val demoKind: String? = if (debuggable) extras?.getStringExtra("demo_secure") else null
    var granted by remember { mutableStateOf(demoFeed != null || ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Camera permission needed", color = Color.White) }
        return
    }
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf("Point at a Comb Code") }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (debuggable) { val e = extras?.getStringExtra("demo_result"); if (e != null) { val t0 = withFrameMillis { it }; while (withFrameMillis { it } - t0 < 2500) {}; result = e } } }
    var box by remember { mutableStateOf<FloatArray?>(null) }
    var boxAt by remember { mutableStateOf(0L) }
    val engineRef = remember { arrayOfNulls<ReaderEngine>(1) }
    val camRef = remember { arrayOfNulls<androidx.camera.core.Camera>(1) }
    val tunerRef = remember { arrayOfNulls<CamTuner>(1) }
    var quad by remember { mutableStateOf<FloatArray?>(null) }
    var photoBmp by remember { mutableStateOf<Bitmap?>(null) }
    var photoRead by remember { mutableStateOf(false) }
    LaunchedEffect(result) { if (result == null && photoRead) { photoBmp = null; photoRead = false } }
    val tracker = remember { QuadTracker(predict = false) }
    val quadLead = remember { QuadLead() }
    val visualLock: BoxLock = remember { VisualLock() }
    LaunchedEffect(boxAt) { kotlinx.coroutines.delay(1100); if (System.currentTimeMillis() - boxAt >= 1050) { box = null; visualLock.reset() } }
    val locating = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var badRead by remember { mutableStateOf(false) }
    LaunchedEffect(result != null) { if (result == null) { quad = null; tracker.reset(); quadLead.reset(); engineRef[0]?.trackStop() } }
    var tapPt by remember { mutableStateOf<Offset?>(null) }
    val tapAnim = remember { Animatable(0f) }
    LaunchedEffect(tapPt) { if (tapPt != null) { tapAnim.snapTo(0f); tapAnim.animateTo(1f, tween(450, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))); delay(300); tapAnim.animateTo(2f, tween(200)); tapPt = null } }
    var torch by remember { mutableStateOf(false) }
    val haptic0 = androidx.compose.ui.platform.LocalHapticFeedback.current
    val busy = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var lastBlind = 0L; var lastBoxed = 0L
    var failN by remember { mutableIntStateOf(0) }   // consecutive failed reads; camera adaptation only runs while this is > 0
    val tuneBusy = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val tuneExec = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    var feedBmp by remember { mutableStateOf<Bitmap?>(null) }
    var feedCode by remember { mutableStateOf<Bitmap?>(null) }
    var showCode by remember { mutableStateOf(false) }
    if (demoFeed != null) {
        LaunchedEffect(Unit) { feedBmp = buildFeed(demoFeed, false); if (demoKind == "own") DemoKey.own = SigningKey.get(ctx); feedCode = withContext(kotlinx.coroutines.Dispatchers.Default) { buildFeed(demoFeed, true, demoKind) } }
        LaunchedEffect(Unit) { val t0 = withFrameMillis { it }; while (withFrameMillis { it } - t0 < 1800) {}; showCode = true }
    }
    DisposableEffect(Unit) { onDispose { engineRef[0]?.destroy(); engineRef[0] = null } }
    DisposableEffect(Unit) { CoverLogo.active = true; onDispose { CoverLogo.active = false } }
    Box(Modifier.fillMaxSize()) {
        if (demoFeed != null) {
            val cur = if (showCode) feedCode else feedBmp
            cur?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
            AndroidView(modifier = Modifier.size(1.dp), factory = { c ->
                val root = android.widget.FrameLayout(c)
                val engine = ReaderEngine(c, root); engineRef[0] = engine
                engine.onBox = { b -> locating.set(false); val hb = visualLock.update(b, System.currentTimeMillis()); if (hb == null) { if (b == null) box = null } else { box = hb; if (b != null) boxAt = System.currentTimeMillis(); if (result != null && tracker.active) tracker.update(hb, System.nanoTime() / 1000000)?.let { quad = it } } }
                val h = android.os.Handler(android.os.Looper.getMainLooper())
                val loop = object : Runnable { override fun run() {
                    val bm = if (showCode) feedCode else null
                    if (bm != null && result == null && engine.ready && busy.compareAndSet(false, true)) {
                        engine.decode(bm) { r -> android.util.Log.i("DEMO", "decode ok=${r.ok} ms=${r.ms} json=${r.json.take(60)}"); if (!r.ok) engine.locate(bm); busy.set(false); if (r.ok) { quad = quadOf(r.json, bm.width, bm.height); quad?.let { tracker.start(it) }; android.util.Log.i("DEMO", "quad=${quad?.toList()}"); result = r.json; status = "Read in ${r.ms} ms" } }
                    }
                    h.postDelayed(this, 120) } }
                h.postDelayed(loop, 300)
                root
            })
        } else
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            val root = android.widget.FrameLayout(c)
            val pv = PreviewView(c).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE; scaleType = PreviewView.ScaleType.FILL_CENTER }
            root.addView(pv, android.widget.FrameLayout.LayoutParams(-1, -1))
            val engine = ReaderEngine(c, root); engineRef[0] = engine
            engine.onBox = { b -> locating.set(false); val hb = visualLock.update(b, System.currentTimeMillis()); if (hb == null) { if (b == null) box = null } else { box = hb; if (b != null) boxAt = System.currentTimeMillis(); if (result != null && tracker.active) tracker.update(hb, System.nanoTime() / 1000000)?.let { quad = it } } }
            val fut = ProcessCameraProvider.getInstance(c)
            fut.addListener({
                val p = fut.get()
                fun opts(b: androidx.camera.camera2.interop.Camera2Interop.Extender<*>) {
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE, android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE, android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE_ON)
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE, android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE_AUTO)
                    b.setCaptureRequestOption(android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE, android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE_FAST)
                }
                val pb = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(androidx.camera.core.resolutionselector.AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(1440, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()); opts(androidx.camera.camera2.interop.Camera2Interop.Extender(pb))
                val prev = pb.build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                val ab = ImageAnalysis.Builder(); opts(androidx.camera.camera2.interop.Camera2Interop.Extender(ab))
                val ana = ab
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .build()
                ana.setAnalyzer(ContextCompat.getMainExecutor(c).let { java.util.concurrent.Executors.newSingleThreadExecutor() }) { img ->
                    if (photoBmp != null) { img.close(); return@setAnalyzer }
                    if (result != null) {
                        if (!engine.ready || !tracker.active || !locating.compareAndSet(false, true)) { img.close(); return@setAnalyzer }
                        val capMs = System.currentTimeMillis()
                        val rot0 = img.imageInfo.rotationDegrees
                        var b0 = img.toBitmap(); img.close()
                        if (rot0 != 0) { val m = android.graphics.Matrix().apply { postRotate(rot0.toFloat()) }; b0 = Bitmap.createBitmap(b0, 0, 0, b0.width, b0.height, m, false) }
                        engine.track(b0) { q, lost ->
                            locating.set(false)
                            if (result != null && tracker.active) {
                                if (q != null) { val ql = quadLead.update(q, capMs, System.currentTimeMillis()); quad = FloatArray(10).also { for (i in 0..7) it[i] = ql[i]; it[8] = b0.width.toFloat(); it[9] = b0.height.toFloat() } }
                                else if (lost) { quad = null; box = null; quadLead.reset() }
                            }
                        }
                        return@setAnalyzer
                    }
                    if (!engine.ready || !busy.compareAndSet(false, true)) { img.close(); return@setAnalyzer }
                    val rot = img.imageInfo.rotationDegrees
                    var bmp = img.toBitmap(); img.close()
                    if (rot != 0) { val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }; bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, false) }
                    var lz = 0f
                    val tuner = tunerRef[0]; val bx = box
                    // gate: locator first (about 20 ms). No code area -> rejected right away. A code the locator cannot box (very large) still gets a decode, at most once per 1.5 s.
                    val decodeIt = { budgetMs: Long ->
                        engine.decode(bmp, budgetMs) { r ->
                            if (!r.ok) failN++ else failN = 0
                            busy.set(false)
                            if (r.ok) { quad = quadOf(r.json, bmp.width, bmp.height); quad?.let { tracker.start(it) }; quadLead.reset(); engine.trackStart(r.json); result = r.json; status = "Read in ${r.ms} ms" } else status = "Searching... (${r.json.take(40)})"
                        }
                    }
                    // steady state (a code was boxed in the last 400 ms): decode straight away, no gate, no added latency
                    if (System.currentTimeMillis() - lastBoxed < 400) decodeIt(ScanPolicy.budget(true, true))
                    else if (CodeLike.flat(bmp)) { busy.set(false); failN++; status = "Searching..." }   // no detail at all: nothing to read, skip gate and decode
                    else {
                        lz = LatticeGate.score(bmp)
                        engine.locateGate(bmp) { gb ->
                            val now = System.currentTimeMillis()
                            if (gb != null) lastBoxed = now
                            if (gb == null && lz < ScanPolicy.LATTICE_REJECT) { busy.set(false); failN++; status = "Searching..."; return@locateGate }   // no box and no lattice structure: instant reject
                            if (gb == null && now - lastBlind < 1500) { busy.set(false); failN++; status = "Searching..."; return@locateGate }
                            if (gb == null) lastBlind = now
                            decodeIt(if (gb == null && lz < ScanPolicy.LATTICE_MID) minOf(ScanPolicy.MID_BUDGET_MS, ScanPolicy.budget(false, false)) else ScanPolicy.budget(false, gb != null))   // a box from the locator outranks the lattice score
                        }
                    }
                    // adaptation: after the decode was dispatched, on its own thread, latest-only, and only while reads are failing
                    if (failN > 0 && tuner != null && tuneBusy.compareAndSet(false, true)) tuneExec.execute { try { tuner.onFrame(bmp, bx, false) } finally { tuneBusy.set(false) } }
                }
                p.unbindAll()
                val cam = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, prev, ana)
                camRef[0] = cam
                tunerRef[0] = CamTuner(cam, pv)
                val sd = android.view.ScaleGestureDetector(c, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
                        val z = cam.cameraInfo.zoomState.value ?: return true
                        cam.cameraControl.setZoomRatio((z.zoomRatio * d.scaleFactor).coerceIn(z.minZoomRatio, z.maxZoomRatio)); return true
                    }
                })
                var pinched = false
                pv.setOnTouchListener { v, ev ->
                    sd.onTouchEvent(ev)
                    if (ev.pointerCount > 1 || sd.isInProgress) pinched = true
                    if (ev.action == android.view.MotionEvent.ACTION_DOWN) pinched = false
                    if (ev.action == android.view.MotionEvent.ACTION_UP && !pinched) {
                        tapPt = Offset(ev.x, ev.y)
                        tunerRef[0]?.focusAt(ev.x, ev.y)
                        v.performClick()
                    }
                    true
                }
            }, ContextCompat.getMainExecutor(c))
            root
        })
        photoBmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().background(Color.Black), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
        // contrast scrims
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(180.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(340.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
        Reticle(locked = result != null, box = box, quad = quad, bad = badRead)
        tapPt?.let { tp -> Canvas(Modifier.fillMaxSize()) { val tv = minOf(tapAnim.value, 1f); val r = 44.dp.toPx() * (1.35f - 0.35f * tv); drawCircle(Color.White.copy(alpha = minOf(1f, tapAnim.value * 6f) * (1f - tv * 0.4f) * (2f - tapAnim.value).coerceIn(0f, 1f)), r, tp, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx())) } }
        val pulse by animateFloatAsState(if (result != null) 0f else 0f, label = "x")
        val edge = remember { Animatable(0f) }
        LaunchedEffect(result != null) { if (result != null) { edge.snapTo(0f); edge.animateTo(0.55f, tween(120)); edge.animateTo(0f, tween(650)) } }
        if (edge.value > 0.01f) Box(Modifier.fillMaxSize().border(10.dp, Good.copy(alpha = edge.value), RoundedCornerShape(36.dp)))
        val hint = tunerRef[0]?.lowLight?.value == true && !torch
        val hp by rememberInfiniteTransition(label = "th").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "thp")
        val torchBg by animateColorAsState(if (torch) Color.White else if (hint) Color.White.copy(alpha = 0.25f + 0.35f * hp) else Color(0x66000000), tween(200), label = "tb")
        val torchIc by animateColorAsState(if (torch) Color.Black else Color.White, tween(200), label = "ti")
        val torchDot by animateColorAsState(if (torch) Color.White else Color(0xFF222226), tween(200), label = "td")
        if (demoFeed != null || camRef[0]?.cameraInfo?.hasFlashUnit() != false) Box(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).testTag("torch").size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(torchBg).border(1.dp, Color(0x26FFFFFF), androidx.compose.foundation.shape.CircleShape)
                .clickable { torch = !torch; haptic0.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); camRef[0]?.cameraControl?.enableTorch(torch) },
            contentAlignment = Alignment.Center
        ) {
            val ic = torchIc
            Canvas(Modifier.size(22.dp)) {
                val w = size.width; val h = size.height
                val p = androidx.compose.ui.graphics.Path().apply { moveTo(w * .22f, 0f); lineTo(w * .78f, 0f); lineTo(w * .78f, h * .2f); lineTo(w * .64f, h * .34f); lineTo(w * .36f, h * .34f); lineTo(w * .22f, h * .2f); close() }
                drawPath(p, ic)
                drawRoundRect(ic, Offset(w * .36f, h * .42f), androidx.compose.ui.geometry.Size(w * .28f, h * .58f), androidx.compose.ui.geometry.CornerRadius(w * .1f))
                drawCircle(torchDot, w * .06f, Offset(w * .5f, h * .62f))
            }
        }
        val ctxP = LocalContext.current
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val eng = engineRef[0]
            if (uri != null && eng != null) Thread {
                val ui = android.os.Handler(android.os.Looper.getMainLooper())
                val bmp = try { decodePhoto(ctxP, uri) } catch (e: Throwable) { null }
                if (bmp == null) { ui.post { android.widget.Toast.makeText(ctxP, "Could not open that photo", android.widget.Toast.LENGTH_SHORT).show() }; return@Thread }
                var w = 0; while (!eng.ready && w < 100) { Thread.sleep(50); w++ }
                while (!busy.compareAndSet(false, true)) Thread.sleep(30)
                ui.post {
                    result = null; quad = null; photoRead = false; photoBmp = bmp
                    eng.decodePhoto(bmp, ScanPolicy.STILL_BUDGET_MS) { r ->
                        busy.set(false)
                        if (r.ok) { quad = quadOf(r.json, bmp.width, bmp.height); photoRead = true; result = r.json; status = "Read in ${r.ms} ms" }
                        else android.widget.Toast.makeText(ctxP, "No Comb Code found in that photo", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        }
        if (photoBmp != null) Box(
            Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp).testTag("photoBack").size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color(0x66000000)).border(1.dp, Color(0x26FFFFFF), androidx.compose.foundation.shape.CircleShape)
                .clickable { haptic0.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); photoBmp = null; photoRead = false; result = null; quad = null; tracker.reset(); status = "Point at a Comb Code" },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(22.dp)) {
                val w = size.width; val h = size.height
                val a = androidx.compose.ui.graphics.Path().apply { moveTo(w * .62f, h * .16f); lineTo(w * .26f, h * .5f); lineTo(w * .62f, h * .84f) }
                drawPath(a, Color.White, style = androidx.compose.ui.graphics.drawscope.Stroke(w * .12f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        } else Box(
            Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp).testTag("gallery").size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color(0x66000000)).border(1.dp, Color(0x26FFFFFF), androidx.compose.foundation.shape.CircleShape)
                .clickable { haptic0.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(22.dp)) {
                val w = size.width; val h = size.height
                drawRoundRect(Color.White, Offset(w * .04f, h * .12f), androidx.compose.ui.geometry.Size(w * .92f, h * .76f), androidx.compose.ui.geometry.CornerRadius(w * .14f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * .1f))
                val m = androidx.compose.ui.graphics.Path().apply { moveTo(w * .14f, h * .78f); lineTo(w * .4f, h * .46f); lineTo(w * .58f, h * .66f); lineTo(w * .7f, h * .54f); lineTo(w * .88f, h * .78f); close() }
                drawPath(m, Color.White)
                drawCircle(Color.White, w * .08f, Offset(w * .7f, h * .3f))
            }
        }
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val ctxS = LocalContext.current
        val wifiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
        fun connectWifi(wn: WifiNet) {
            val b = android.net.wifi.WifiNetworkSuggestion.Builder().setSsid(wn.ssid).setIsHiddenSsid(wn.hidden)
            if (wn.sec == "WPA" || wn.sec.startsWith("WPA")) b.setWpa2Passphrase(wn.pass)
            val i = android.content.Intent(android.provider.Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(android.provider.Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(b.build()))
            try { wifiLauncher.launch(i) } catch (_: Exception) { ctxS.startActivity(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) }
        }
        var trustVer by remember { mutableStateOf(0) }
        var trustAsk by remember { mutableStateOf<String?>(null) }
        val issuers = remember(trustVer) { SecureReader.issuers(ctxS) + TrustStore.list(ctxS) + (if (demoKind != null && demoKind != "unknown") listOf(Issuers.Issuer("Demo Signer", Secure.fingerprint(DemoKey.pub))) else emptyList()) }
        var unlocked by remember(result) { mutableStateOf<Reading?>(null) }
        var sheetOpen by remember(result) { mutableStateOf(false) }
        val base = remember(result, trustVer) { result?.let { r -> decodedBytes(r)?.let { SecureReader.interpret(it, issuers) } ?: Reading.Plain(decodedText(r) ?: r, SigInfo.none) } }
        val reading0 = unlocked ?: base
        var held by remember { mutableStateOf<Reading?>(null) }
        if (reading0 != null) held = reading0
        val reading = reading0 ?: held
        val txt = (reading as? Reading.Plain)?.text
        LaunchedEffect(reading0 is Reading.Bad) { badRead = reading0 is Reading.Bad }
        LaunchedEffect(base) { if (base is Reading.Locked) { delay(450); sheetOpen = true } }
        if (sheetOpen && reading0 is Reading.Locked) PasswordSheet(reading0, issuers, onOpen = { unlocked = it; sheetOpen = false }, onDismiss = { sheetOpen = false })
        LaunchedEffect(result != null) { if (result != null && base !is Reading.Locked) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) }
        val P = LocalPal.current
        var cardReady by remember { mutableStateOf(false) }
        LaunchedEffect(result) { if (result != null) { delay(280); cardReady = true } else cardReady = false }
        val cardKey = when { reading is Reading.Locked -> 0; reading is Reading.Bad -> 1; txt != null && Payloads.parse(txt) != null -> 2; else -> 3 }
        var lastKey by remember { mutableStateOf(3) }
        if (reading != null) lastKey = cardKey
        val decel = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)   // ease-in-out: starts slow, speeds up, settles slowly
        androidx.compose.animation.AnimatedVisibility(
            visible = reading0 != null && cardReady, modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically(tween(380, easing = decel)) { it / 2 } + androidx.compose.animation.fadeIn(tween(240)) + androidx.compose.animation.scaleIn(tween(380, easing = decel), initialScale = 0.95f),
            exit = androidx.compose.animation.slideOutVertically(tween(320, easing = decel)) { it / 2 } + androidx.compose.animation.fadeOut(tween(200)) + androidx.compose.animation.scaleOut(tween(320, easing = decel), targetScale = 0.97f)
        ) {
            var dragY by remember { mutableStateOf(0f) }
            val dragA by animateFloatAsState(dragY, if (dragY == 0f) spring(0.8f, 400f) else spring(stiffness = 4000f), label = "drag")
            Column(Modifier.testTag("result_card").offset { androidx.compose.ui.unit.IntOffset(0, dragA.toInt()) }.pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = { if (dragY > 160f) { result = null; status = "Point at a Comb Code" }; dragY = 0f }, onDragCancel = { dragY = 0f }) { _, d -> dragY = (dragY + d).coerceAtLeast(0f) }
            }.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp).padding(bottom = 84.dp).clip(RoundedCornerShape(32.dp)).background(P.card).border(1.dp, P.border, RoundedCornerShape(32.dp)).padding(horizontal = 22.dp, vertical = 20.dp).animateContentSize(tween(240, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Accent))
                    Spacer(Modifier.width(8.dp))
                    Text("COMB CODE", color = P.accentText, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                    Spacer(Modifier.weight(1f))
                    Text("Rescan", color = P.sub, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { result = null; status = "Point at a Comb Code" }.padding(horizontal = 10.dp, vertical = 6.dp))
                }
                val showBadge = reading != null && reading !is Reading.Bad && reading.sig.state != SigInfo.NONE
                androidx.compose.animation.AnimatedVisibility(showBadge) { Column { Spacer(Modifier.height(12.dp)); reading?.sig?.let { sg -> SigBadge(sg, onTap = if (sg.state == SigInfo.UNKNOWN) ({ trustAsk = sg.fp }) else null) } } }
                trustAsk?.let { fp -> TrustDialog(fp, onTrust = { TrustStore.add(ctxS, fp); trustVer++; trustAsk = null }, onCancel = { trustAsk = null }) }
                Spacer(Modifier.height(12.dp))
                val c = LocalContext.current
                Crossfade(targetState = if (reading != null) cardKey else lastKey, animationSpec = tween(220), label = "cardc") { ck -> Column {
                if (ck == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) { LockGlyph(Modifier.size(34.dp)); Spacer(Modifier.width(12.dp)); Column { Text("Locked", color = P.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold); Text("Password required", color = P.sub, fontSize = 14.sp) } }
                    Spacer(Modifier.height(18.dp))
                    PillButton("Enter password", primary = true, modifier = Modifier.fillMaxWidth()) { sheetOpen = true }
                } else if (ck == 1 && reading is Reading.Bad) {
                    val inval = reading.sig.state == SigInfo.INVALID
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Bad.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.size(13.dp)) {
                                val w = 2.4.dp.toPx()
                                drawLine(Bad, Offset(0f, 0f), Offset(size.width, size.height), w, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(Bad, Offset(size.width, 0f), Offset(0f, size.height), w, androidx.compose.ui.graphics.StrokeCap.Round)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(if (inval) "Not verified" else "Can't open this code", color = P.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
                            Text(if (inval) "This code was changed after it was signed." else reading.msg, color = P.sub, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2)
                        }
                    }
                    if (inval && reading.sig.fp.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Signer " + reading.sig.fp, color = P.sub2, fontSize = 12.sp, letterSpacing = 0.4.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(P.borderSoft).padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    PillButton("Scan again", modifier = Modifier.fillMaxWidth()) { result = null; status = "Point at a Comb Code" }
                } else if (ck == 2 && txt != null && Payloads.parse(txt) != null) {
                    val pp = Payloads.parse(txt)!!
                    Text(pp.label, color = when (pp.tone) { 1 -> P.good; 2 -> P.bad; else -> P.sub }, fontSize = 14.sp, fontWeight = if (pp.tone != 0) FontWeight.SemiBold else null, modifier = Modifier.testTag("typed_label"))
                    Text(pp.title, color = P.text, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, maxLines = if (pp.kind == "ticket") 6 else 2, modifier = Modifier.testTag("typed_title"))
                    if (pp.detail.isNotEmpty()) Text(pp.detail, color = P.sub, fontSize = 14.sp, maxLines = if (pp.kind == "ticket") 5 else 3)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (pp.action != null) PillButton(pp.action, primary = true, modifier = Modifier.weight(1.5f).testTag("typed_action")) { if (pp.kind == "wifi") Wifi.parse(txt)?.let { connectWifi(it) } else pp.run?.invoke(c) }
                        PillButton("Copy", primary = pp.action == null, modifier = Modifier.weight(1f)) { (c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Comb Code", txt)) }
                    }
                } else if (ck == 3) {
                val sc = androidx.compose.foundation.rememberScrollState()
                val maxTextH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f - 170f).dp
                Box(Modifier.heightIn(max = maxTextH)) {
                    Column(Modifier.testTag("result_text").verticalScroll(sc)) {
                        if (txt != null && txt.startsWith("http", ignoreCase = true)) UrlText(txt) { try { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(txt))) } catch (_: Exception) {} } else Text(txt ?: "", color = P.text, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, maxLines = Int.MAX_VALUE, letterSpacing = (-0.2).sp)
                    }
                    if (sc.canScrollForward) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, P.card))))
                }
                Spacer(Modifier.height(18.dp))
                val isUrl = txt?.startsWith("http") == true
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isUrl) PillButton("Open", primary = true, modifier = Modifier.weight(1.25f)) { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(txt))) }
                    PillButton("Copy", primary = !isUrl, modifier = Modifier.weight(1f)) { (c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Comb Code", txt)) }
                    PillButton("Share", modifier = Modifier.weight(1f)) {
                        val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, txt) }
                        c.startActivity(android.content.Intent.createChooser(i, null))
                    }
                }
                }
                } }
            }
        }
        val tracked = box != null
        androidx.compose.animation.AnimatedVisibility(visible = result == null, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp), enter = androidx.compose.animation.fadeIn(tween(240)) + androidx.compose.animation.slideInVertically(tween(240)) { it / 3 }, exit = androidx.compose.animation.fadeOut(tween(160))) {
            val dotC by animateColorAsState(if (tracked) Accent else Color(0x88FFFFFF), tween(200), label = "dot")
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x80000000)).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(dotC))
                Spacer(Modifier.width(9.dp))
                Crossfade(targetState = tracked, animationSpec = tween(200), label = "st") { tk -> Text(if (tk) "Hold steady" else "Point at a Comb Code", color = Color.White.copy(alpha = .92f), fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            }
        }
    }
}

fun quadOf(json: String, fw: Int, fh: Int): FloatArray? = try {
    val q = org.json.JSONObject(json).optJSONArray("quad")
    if (q == null || q.length() != 4) null else FloatArray(10).also {
        for (i in 0..3) { val p = q.getJSONArray(i); it[2 * i] = p.getDouble(0).toFloat(); it[2 * i + 1] = p.getDouble(1).toFloat() }
        it[8] = fw.toFloat(); it[9] = fh.toFloat()
    }
} catch (e: Exception) { null }

@Composable
fun Reticle(locked: Boolean, box: FloatArray?, quad: FloatArray?, bad: Boolean = false) {
    val inf = rememberInfiniteTransition(label = "r")
    val ph by inf.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "ph")
    var vw by remember { mutableStateOf(0f) }; var vh by remember { mutableStateOf(0f) }
    val tracked = box != null || quad != null
    val t = FloatArray(8)
    if (vw > 0f) {
        if (quad != null) {
            val fw = quad[8]; val fh = quad[9]; val sc = maxOf(vw / fw, vh / fh)
            val ox = (vw - fw * sc) / 2; val oy = (vh - fh * sc) / 2
            for (i in 0..3) { t[2 * i] = quad[2 * i] * sc + ox; t[2 * i + 1] = quad[2 * i + 1] * sc + oy }
        } else {
            var tl: Float; var tt: Float; var tr: Float; var tb: Float
            if (box != null) {
                val fw = box[4]; val fh = box[5]; val sc = maxOf(vw / fw, vh / fh)
                val ox = (vw - fw * sc) / 2; val oy = (vh - fh * sc) / 2
                val cx = (box[0] + box[2] / 2) * sc + ox; val cy = (box[1] + box[3] / 2) * sc + oy
                val half = maxOf(box[2], box[3]) * sc * 0.667f / 2 * 1.1f
                val m = 40f; val hf = minOf(half, minOf(vw, vh) / 2 - m)
                val ccx = cx.coerceIn(m + hf, vw - m - hf); val ccy = cy.coerceIn(m + hf, vh - m - hf)
                tl = ccx - hf; tr = ccx + hf; tt = ccy - hf; tb = ccy + hf
            } else {
                val side = minOf(vw, vh) * 0.62f
                val cx = vw / 2; val cy = vh * 0.46f
                tl = cx - side / 2; tr = cx + side / 2; tt = cy - side / 2; tb = cy + side / 2
            }
            t[0] = tl; t[1] = tt; t[2] = tr; t[3] = tt; t[4] = tr; t[5] = tb; t[6] = tl; t[7] = tb
        }
    }
    val spec: FiniteAnimationSpec<Float> = if (tracked) tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing) else spring(0.9f, 220f)
    val jit by animateFloatAsState(if (tracked) 0f else 1f, tween(250), label = "jit")
    val a = List(8) { animateFloatAsState(t[it], spec, label = "p$it").value }
    val col by animateColorAsState(if (bad) Bad else if (locked) Accent else Color.White.copy(alpha = if (tracked) 1f else 0.78f), tween(180), label = "c")
    Canvas(Modifier.fillMaxSize().onSizeChanged { vw = it.width.toFloat(); vh = it.height.toFloat() }) {
        if (vw <= 0f) return@Canvas
        val amp = 3.5.dp.toPx() * jit
        fun jx(i: Int) = amp * Math.sin(ph * (7.0 + 2.3 * i) + i * 1.7).toFloat()
        fun jy(i: Int) = amp * Math.cos(ph * (8.0 + 1.9 * i) + i * 2.9).toFloat()
        val px = FloatArray(4) { a[2 * it] + jx(it) }
        val py = FloatArray(4) { a[2 * it + 1] + jy(it) }
        fun corners(c: Color, w: Float) {
            val st = androidx.compose.ui.graphics.drawscope.Stroke(width = w, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
            for (i in 0..3) {
                val n = (i + 1) % 4; val pv = (i + 3) % 4
                val d1x = px[n] - px[i]; val d1y = py[n] - py[i]; val d2x = px[pv] - px[i]; val d2y = py[pv] - py[i]
                val l1 = Math.hypot(d1x.toDouble(), d1y.toDouble()).toFloat(); val l2 = Math.hypot(d2x.toDouble(), d2y.toDouble()).toFloat()
                if (l1 < 1f || l2 < 1f) continue
                val k1 = l1 * 0.2f / l1; val k2 = l2 * 0.2f / l2
                val p = androidx.compose.ui.graphics.Path().apply { moveTo(px[i] + d2x * k2, py[i] + d2y * k2); lineTo(px[i], py[i]); lineTo(px[i] + d1x * k1, py[i] + d1y * k1) }
                drawPath(p, c, style = st)
            }
        }
        corners(col.copy(alpha = 0.22f), 11.dp.toPx()); corners(col, 4.5.dp.toPx())
    }
}

@Composable
private fun Seg(label: String, sel: Boolean, onClick: () -> Unit) {
    val P = LocalPal.current
    val ease = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val k by animateFloatAsState(if (sel) 1f else 0f, tween(300, easing = ease), label = "sk")
    val bg by animateColorAsState(if (sel) P.thumb else P.chipOff, tween(300, easing = ease), label = "sb")
    Row(Modifier.clip(RoundedCornerShape(50)).background(bg).border(1.dp, if (sel) P.border else P.borderSoft, RoundedCornerShape(50)).clickable(onClick = onClick).padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = if (sel) P.text else P.sub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(10.dp))
        // sliding knob: the same ease-in-out, no color-only change
        Box(Modifier.width(34.dp).height(20.dp).clip(RoundedCornerShape(50)).background(if (sel) P.text else P.borderSoft)) {
            Box(Modifier.offset(x = (3f + 14f * k).dp, y = 3.dp).size(14.dp).clip(RoundedCornerShape(50)).background(if (sel) P.thumb else P.chipOff))
        }
    }
}

object CreateProbe {
    @Volatile var lastAppliedPw: String? = null
    @Volatile var lastAppliedAt: Long = 0
    @Volatile var applyCount: Int = 0
    var scrollState: androidx.compose.foundation.ScrollState? = null
}

@Composable
fun CreateScreen() {
    val P = LocalPal.current
    var text by remember { mutableStateOf("https://getcombcode.github.io/") }
    var ecc by remember { mutableStateOf(1) }
    var color by remember { mutableStateOf(true) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var lockOn by remember { mutableStateOf(false) }
    var signOn by remember { mutableStateOf(false) }
    var pwd by remember { mutableStateOf("") }
    var sealing by remember { mutableStateOf(false) }
    var ctype by remember { mutableStateOf("text") }
    val fv = remember { mutableStateMapOf<String, String>() }
    val effText = if (ctype == "text") text else Payloads.build(ctype, fv)
    val cx = LocalContext.current
    val keys = remember(signOn) { if (signOn) SigningKey.get(cx) else null }
    val sealMutex = remember { kotlinx.coroutines.sync.Mutex() }
    val gen = remember { intArrayOf(0) }
    LaunchedEffect(effText, ecc, color, lockOn, signOn, pwd) {
        val my = ++gen[0]
        android.util.Log.i("PWLD", "effect start my=" + my + " protect=" + (lockOn && pwd.isNotEmpty() || (signOn && keys != null)))
        val raw = effText.toByteArray(Charsets.UTF_8)
        val wantLock = lockOn && pwd.isNotEmpty()
        val protect = wantLock || (signOn && keys != null)
        sealing = protect
        val payload = if (protect) {
            delay(if (wantLock) 300 else 0)
            var sealed: ByteArray? = null
            sealMutex.withLock {
                if (my == gen[0]) sealed = withContext(kotlinx.coroutines.Dispatchers.Default) { Secure.seal(raw, if (wantLock) pwd else "", "argon2id", keys?.first, keys?.second) }
            }
            android.util.Log.i("PWLD", "sealed my=" + my + " null=" + (sealed == null) + " stale=" + (my != gen[0]))
            if (sealed == null || my != gen[0]) return@LaunchedEffect
            sealed!!
        } else raw
        android.util.Log.i("PWLD", "encode begin my=" + my)
        val r = withContext(kotlinx.coroutines.Dispatchers.Default) { Native.encode(payload, -1, ecc, if (color) 0 else 1, 12) }
        android.util.Log.i("PWLD", "encode done my=" + my + " null=" + (r == null) + " stale=" + (my != gen[0]) + " err=" + (if (r == null) Native.lastError() else ""))
        if (my != gen[0]) return@LaunchedEffect
        sealing = false
        if (r == null) { android.util.Log.i("PWLD", "apply null my=" + my + " err=" + Native.lastError()); bmp = null; err = Native.lastError() } else {
            err = null
            val w = r[0]; val h = r[1]
            bmp = Bitmap.createBitmap(r, 2, w, w, h, Bitmap.Config.ARGB_8888)
            android.util.Log.i("PWLD", "applied my=" + my + " w=" + w + " h=" + h + " bmpSet=" + (bmp != null))
            CreateProbe.lastAppliedPw = if (wantLock) pwd else ""; CreateProbe.lastAppliedAt = System.currentTimeMillis(); CreateProbe.applyCount++
        }
    }
    val focusMgr = androidx.compose.ui.platform.LocalFocusManager.current
    val previewBlock: @Composable ColumnScope.(Boolean) -> Unit = { wide ->
        Text("Create", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = P.text, letterSpacing = (-0.5).sp)
        Spacer(Modifier.height(4.dp))
        Text("Turn any text or link into a Comb Code.", fontSize = 15.sp, color = P.sub)
        Spacer(Modifier.height(18.dp))
        Box(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(if (wide) 0.8f else 0.72f).aspectRatio(1f).shadow(24.dp, RoundedCornerShape(32.dp), ambientColor = Accent.copy(alpha = 0.25f), spotColor = Accent.copy(alpha = 0.25f)).clip(RoundedCornerShape(32.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            android.util.Log.i("PWLD", "preview compose bmp=" + (bmp != null) + " sealing=" + sealing)
            Crossfade(targetState = bmp, animationSpec = tween(180), label = "codeimg") { b ->
            if (b != null) {
                val img = b.asImageBitmap()
                Canvas(Modifier.fillMaxSize().padding(26.dp).alpha(if (sealing) 0.25f else 1f).testTag("create_preview")) {
                    val s = minOf(size.width / img.width, size.height / img.height)
                    val w = img.width * s; val h = img.height * s
                    drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.None)
                }
            } else Text(when { err == null -> ""; err!!.contains("large", true) -> "Too long for one code"; else -> err!! }, color = Color(0xFF6E6E73), fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(24.dp))
            }
            if (sealing) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.5.dp); Spacer(Modifier.width(10.dp)); Text("Updating...", color = Color(0xFF6E6E73), fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
        Spacer(Modifier.height(16.dp))
        Text("Scan it with any Comb Code reader", color = P.sub2, fontSize = 14.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(if (wide) 0.8f else 0.72f).align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Save", primary = true, modifier = Modifier.weight(1f).testTag("create_save").alpha(if (sealing) 0.45f else 1f)) { if (!sealing) bmp?.let { CodeExport.save(cx, it) } }
            PillButton("Share", modifier = Modifier.weight(1f).testTag("create_share").alpha(if (sealing) 0.45f else 1f)) { if (!sealing) bmp?.let { CodeExport.share(cx, it) } }
        }
    }
    val formBlock: @Composable ColumnScope.() -> Unit = {
        Spacer(Modifier.height(28.dp))
        SectionLabel("Content")
        SlideChips(Payloads.types.map { it.second }, Payloads.types.indexOfFirst { it.first == ctype }, Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).testTag("type_picker")) { ctype = Payloads.types[it].first }
        Spacer(Modifier.height(14.dp))
        androidx.compose.animation.AnimatedContent(targetState = ctype, transitionSpec = { (androidx.compose.animation.fadeIn(tween(220, delayMillis = 60)) + androidx.compose.animation.slideInVertically(tween(260, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))) { it / 12 }) togetherWith androidx.compose.animation.fadeOut(tween(120)) using androidx.compose.animation.SizeTransform(clip = false) { _, _ -> tween(260, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)) } }, label = "ctype") { ct -> Column {
        if (ct == "text") {
        TextField(text, { text = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).testTag("create_text"), placeholder = { Text("Text or link") }, singleLine = false, maxLines = 3,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, color = P.text),
            colors = TextFieldDefaults.colors(focusedContainerColor = P.field, unfocusedContainerColor = P.field, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent, focusedTextColor = P.text, unfocusedTextColor = P.text))
        }
        if (ct != "text") {
            val fc = TextFieldDefaults.colors(focusedContainerColor = P.field, unfocusedContainerColor = P.field, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent, focusedTextColor = P.text, unfocusedTextColor = P.text)
            Payloads.fields(ct).forEach { (k, l) ->
                androidx.compose.animation.AnimatedVisibility(!(ct == "wifi" && k == "pass" && fv["sec"] == "nopass")) {
                    TextField(fv[k] ?: "", { fv[k] = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(20.dp)).testTag("f_" + k), singleLine = true, placeholder = { Text(l) }, colors = fc)
                }
            }
            if (ct == "wifi") { val secs = listOf("WPA", "WEP", "nopass"); SlideChips(listOf("WPA/WPA2", "WEP", "None"), secs.indexOf(fv["sec"] ?: "WPA").coerceAtLeast(0)) { fv["sec"] = secs[it] } }
        } } }
        val cap = remember(ecc, color) { try { Native.capacity(5, ecc, if (color) 0 else 1) } catch (e: Throwable) { 0 } }
        val nbytes = effText.toByteArray(Charsets.UTF_8).size
        val over = cap > 0 && nbytes > cap
        val cntC by animateColorAsState(if (over) P.bad else P.sub2, tween(240), label = "cnt")
        Text(effText.length.toString() + " characters, " + nbytes + " of " + cap + " bytes" + (if (over) ". Too long for one code. Shorten it or lower error correction." else ""), color = cntC, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp).animateContentSize(tween(240)).testTag("create_count"))
        Spacer(Modifier.height(26.dp))
        SectionLabel("Style")
        SlideChips(listOf("Color", "Black & white"), if (color) 0 else 1) { color = it == 0 }
        Spacer(Modifier.height(26.dp))
        SectionLabel("Error correction")
        SlideChips(listOf("10%", "20%", "30%", "40%"), ecc) { ecc = it }
        Spacer(Modifier.height(26.dp))
        SectionLabel("Security")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Seg("Lock with password", lockOn) { lockOn = !lockOn }; Seg("Sign", signOn) { signOn = !signOn }
        }
        androidx.compose.animation.AnimatedVisibility(lockOn) {
            Column {
                Spacer(Modifier.height(10.dp))
                CreatePasswordField(pwd, { pwd = it }, fc0 = TextFieldDefaults.colors(focusedContainerColor = P.field, unfocusedContainerColor = P.field, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent, focusedTextColor = P.text, unfocusedTextColor = P.text), accent = P.accentText) { pwd = Secure.generatePassphrase() }
                if (pwd.isNotEmpty()) { val st = Secure.strength(pwd); Text("Strength: ${st.third}", color = when (st.second) { 0, 1 -> P.bad; 2 -> P.warn; else -> P.good }, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp)) }
                else Text("Anyone scanning needs this password. It cannot be recovered.", color = P.sub2, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
            }
        }
        androidx.compose.animation.AnimatedVisibility(signOn && keys != null) { if (keys != null) Text("Signed with this device's key  ${Secure.fingerprint(keys.second)}", color = P.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp).testTag("create_fp")) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        val tap = Modifier.fillMaxSize().statusBarsPadding().imePadding().pointerInput(Unit) { detectTapGestures { focusMgr.clearFocus() } }
        if (wide) Box(tap, contentAlignment = Alignment.TopCenter) {
            Row(Modifier.widthIn(max = 1180.dp).fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 28.dp, top = 18.dp, bottom = 120.dp)) { previewBlock(true) }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(end = 28.dp, top = 80.dp, bottom = 120.dp)) { formBlock() }
            }
        } else {
            val csc = androidx.compose.foundation.rememberScrollState()
            CreateProbe.scrollState = csc
            Column(tap.verticalScroll(csc).padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 120.dp)) { previewBlock(false); formBlock() }
        }
    }
}

@Composable
private fun SectionLabel(t: String) {
    Text(t.uppercase(), color = LocalPal.current.sub2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
}

@Composable
fun SlideChips(labels: List<String>, sel: Int, modifier: Modifier = Modifier, onSel: (Int) -> Unit) {
    val xs = remember(labels.size) { mutableStateListOf<Float>().also { l -> repeat(labels.size) { l.add(0f) } } }
    val ws = remember(labels.size) { mutableStateListOf<Float>().also { l -> repeat(labels.size) { l.add(0f) } } }
    val ease = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val si = sel.coerceIn(0, labels.size - 1)
    val tx by animateFloatAsState(xs[si], tween(300, easing = ease), label = "tx")
    val tw by animateFloatAsState(ws[si], tween(300, easing = ease), label = "tw")
    val d = androidx.compose.ui.platform.LocalDensity.current
    val P = LocalPal.current
    Box(modifier) {
        if (tw > 0f) Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(tx.toInt(), 0) }.width(with(d) { tw.toDp() }).height(40.dp).clip(RoundedCornerShape(50)).background(P.thumb).border(1.dp, P.border, RoundedCornerShape(50)))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, l ->
                val c by animateColorAsState(if (i == si) P.text else P.sub, tween(300), label = "c")
                Box(Modifier.testTag("chip_" + l).height(40.dp).clip(RoundedCornerShape(50)).border(1.dp, P.borderSoft, RoundedCornerShape(50))
                    .onGloballyPositioned { xs[i] = it.positionInParent().x; ws[i] = it.size.width.toFloat() }
                    .clickable { onSel(i) }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Text(l, color = c, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun UrlText(url: String, onOpen: () -> Unit) {
    val P = LocalPal.current
    val host = try { android.net.Uri.parse(url).host } catch (e: Exception) { null } ?: url.substringAfter("://").substringBefore('/')
    val rest = url.substringAfter(host, "").let { if (it == "/") "" else it }
    val t = androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(color = P.url, fontWeight = FontWeight.SemiBold, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) { append(host) }
        if (rest.isNotEmpty()) withStyle(androidx.compose.ui.text.SpanStyle(color = P.urlPath)) { append(rest) }
    }
    Text(t, fontSize = 22.sp, lineHeight = 29.sp, maxLines = 40, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen).testTag("url_text"))
}


/** Save to the gallery (Pictures/Comb Code) or share a generated code as a PNG: white quiet margin around the code, crisp scaling. */
object CodeExport {
    private fun image(code: Bitmap): Bitmap {
        val side = maxOf(code.width, code.height); val pad = side / 8; val n = side + 2 * pad
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out); c.drawColor(android.graphics.Color.WHITE)
        c.drawBitmap(code, ((n - code.width) / 2).toFloat(), ((n - code.height) / 2).toFloat(), android.graphics.Paint())
        return out
    }
    fun save(ctx: android.content.Context, code: Bitmap) {
        val img = image(code)
        val name = "comb-code-" + System.currentTimeMillis() + ".png"
        try {
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name); put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (android.os.Build.VERSION.SDK_INT >= 29) { put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Comb Code"); put(android.provider.MediaStore.Images.Media.IS_PENDING, 1) }
            }
            val r = ctx.contentResolver
            val uri = r.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: throw java.io.IOException("no uri")
            r.openOutputStream(uri)!!.use { img.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (android.os.Build.VERSION.SDK_INT >= 29) { cv.clear(); cv.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0); r.update(uri, cv, null, null) }
            android.widget.Toast.makeText(ctx, "Saved to Pictures/Comb Code", android.widget.Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { android.widget.Toast.makeText(ctx, "Could not save the image", android.widget.Toast.LENGTH_SHORT).show() }
    }
    fun share(ctx: android.content.Context, code: Bitmap) {
        try {
            val dir = java.io.File(ctx.cacheDir, "share"); dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val f = java.io.File(dir, "comb-code.png")
            f.outputStream().use { image(code).compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "image/png"; putExtra(android.content.Intent.EXTRA_STREAM, uri); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            ctx.startActivity(android.content.Intent.createChooser(i, null))
        } catch (e: Exception) { android.widget.Toast.makeText(ctx, "Could not share the image", android.widget.Toast.LENGTH_SHORT).show() }
    }
}

/** Opens a picked photo for the reader: upright, at most 2400 px on the long side. */
private fun decodePhoto(ctx: android.content.Context, uri: android.net.Uri): Bitmap? {
    val cr = ctx.contentResolver
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
    var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= 2400) k *= 2
    val d = android.graphics.BitmapFactory.Options().apply { inSampleSize = k; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    var b = cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, d) } ?: return null
    val rot = try { cr.openInputStream(uri)?.use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees } ?: 0 } catch (e: Throwable) { 0 }
    if (rot != 0) { val m = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }; b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, false) }
    return b
}


/** Password entry on the Create screen. The text wraps over up to four lines, so a long password is always fully in view and the caret never leaves the field; a single line did not scroll to the caret. */
@Composable
fun CreatePasswordField(value: String, onChange: (String) -> Unit, fc0: androidx.compose.material3.TextFieldColors, accent: Color, onGenerate: () -> Unit) {
    TextField(value, { onChange(it.replace("\n", "").replace("\r", "")) }, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).testTag("create_pw"),
        minLines = 1, maxLines = 4, placeholder = { Text("Password") },
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        trailingIcon = { Text("Generate", color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onGenerate() }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("create_pw_generate")) },
        colors = fc0)
}
