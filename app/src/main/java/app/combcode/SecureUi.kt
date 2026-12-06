package app.combcode

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Good = Color(0xFF34D17A)
val Warn = Color(0xFFFFB84D)
val Bad = Color(0xFFFF6B63)

@Composable
fun SigBadge(sig: SigInfo, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null) {
    if (sig.state == SigInfo.NONE) return
    val P = LocalPal.current
    val (c, label) = when (sig.state) {
        SigInfo.VERIFIED -> P.good to (if (sig.name == "you") "Signed by you" else if (sig.name == TrustStore.NAME) "Trusted signer" else "Verified by ${sig.name}")
        SigInfo.UNKNOWN -> P.sub to "Signed by another key"
        else -> P.bad to "Not verified"
    }
    Row(modifier.testTag("sig_badge").clip(RoundedCornerShape(if (onTap != null || sig.fp.isNotEmpty() && sig.state != SigInfo.VERIFIED) 18.dp else 50.dp)).then(if (onTap != null) Modifier.clickable { onTap() } else Modifier).background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(if (onTap != null || sig.fp.isNotEmpty() && sig.state != SigInfo.VERIFIED) 18.dp else 50.dp)).padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(16.dp)) {
            drawCircle(c)
            val s = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            if (sig.state == SigInfo.VERIFIED) {
                drawLine(Color.Black, Offset(size.width * .28f, size.height * .52f), Offset(size.width * .44f, size.height * .68f), s.width, StrokeCap.Round)
                drawLine(Color.Black, Offset(size.width * .44f, size.height * .68f), Offset(size.width * .74f, size.height * .34f), s.width, StrokeCap.Round)
            } else if (sig.state == SigInfo.INVALID) {
                drawLine(Color.Black, Offset(size.width * .32f, size.height * .32f), Offset(size.width * .68f, size.height * .68f), s.width, StrokeCap.Round)
                drawLine(Color.Black, Offset(size.width * .68f, size.height * .32f), Offset(size.width * .32f, size.height * .68f), s.width, StrokeCap.Round)
            } else {
                drawLine(Color.Black, Offset(size.width * .5f, size.height * .28f), Offset(size.width * .5f, size.height * .55f), s.width, StrokeCap.Round)
                drawCircle(Color.Black, 1.4.dp.toPx(), Offset(size.width * .5f, size.height * .72f))
            }
        }
        Spacer(Modifier.width(7.dp))
        Column {
            Text(label, color = c, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (onTap != null) Text("Tap to trust", color = c.copy(alpha = .7f), fontSize = 11.sp)
            if (sig.fp.isNotEmpty() && (sig.state != SigInfo.VERIFIED || sig.name == TrustStore.NAME)) Text(sig.fp, color = c.copy(alpha = .7f), fontSize = 11.sp, letterSpacing = 0.4.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordSheet(locked: Reading.Locked, issuers: List<Issuers.Issuer>, onOpen: (Reading) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pw by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { focus.requestFocus() } catch (_: Exception) {} }
    fun submit() {
        if (pw.isEmpty() || busy) return
        busy = true; err = null
        scope.launch {
            val r = withContext(Dispatchers.Default) { SecureReader.unlock(locked.bytes, pw, issuers) }
            busy = false
            if (r is Reading.Bad) {
                err = r.msg; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                shake.snapTo(0f); shake.animateTo(0f, keyframes { durationMillis = 360; -14f at 50; 12f at 110; -9f at 170; 6f at 230; -3f at 290; 0f at 360 })
            } else { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onOpen(r) }
        }
    }
    val P = LocalPal.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = P.sheet, contentColor = P.text,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), dragHandle = { BottomSheetDefaults.DragHandle(color = P.sub2.copy(alpha = 0.5f)) }) {
        Column(Modifier.fillMaxWidth().testTag("pw_sheet").padding(horizontal = 24.dp).padding(bottom = 28.dp).navigationBarsPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LockGlyph(Modifier.size(40.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Locked Comb Code", color = P.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
                    Text("Enter the password to open it", fontSize = 14.sp, color = P.sub)
                }
            }
            if (locked.sig.state != SigInfo.NONE) { Spacer(Modifier.height(14.dp)); SigBadge(locked.sig) }
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(pw, { pw = it; err = null }, Modifier.fillMaxWidth().focusRequester(focus).graphicsLayer { translationX = shake.value * density }.testTag("pw_field"),
                singleLine = true, placeholder = { Text("Password") }, isError = err != null, shape = RoundedCornerShape(18.dp),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() }),
                trailingIcon = { Text(if (show) "Hide" else "Show", color = P.sub, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { show = !show }.padding(horizontal = 12.dp, vertical = 8.dp)) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = P.border, errorBorderColor = P.bad, cursorColor = P.accentText, focusedContainerColor = P.sheetField, unfocusedContainerColor = P.sheetField, errorContainerColor = P.sheetField, focusedTextColor = P.text, unfocusedTextColor = P.text, errorTextColor = P.text))
            var lastErr by remember { mutableStateOf("") }
            if (err != null) lastErr = err!!
            Box(Modifier.heightIn(min = 26.dp).padding(top = 8.dp)) { androidx.compose.animation.AnimatedVisibility(err != null, enter = androidx.compose.animation.fadeIn(tween(200)) + androidx.compose.animation.slideInVertically(tween(220)) { -it / 2 }, exit = androidx.compose.animation.fadeOut(tween(160))) { Text(lastErr, color = P.bad, fontSize = 13.sp, modifier = Modifier.testTag("pw_error")) } }
            Spacer(Modifier.height(6.dp))
            val ubg by animateColorAsState(if (pw.isEmpty() && !busy) P.btn else if (P.dark) Accent else LightAccent, tween(200), label = "ubg")
            Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(50)).background(ubg).clickable(enabled = !busy) { submit() }.testTag("pw_unlock"), contentAlignment = Alignment.Center) {
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.5.dp); Spacer(Modifier.width(10.dp)); Text("Unlocking", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
                else Text("Unlock", color = if (pw.isEmpty()) P.sub2 else Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun LockGlyph(modifier: Modifier = Modifier, tint: Color = Accent) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val sw = w * 0.075f
        drawRoundRect(tint, Offset(w * .2f, h * .45f), androidx.compose.ui.geometry.Size(w * .6f, h * .4f), androidx.compose.ui.geometry.CornerRadius(w * .1f))
        drawArc(tint, 180f, 180f, false, Offset(w * .3f, h * .14f), androidx.compose.ui.geometry.Size(w * .4f, h * .5f), style = Stroke(sw, cap = StrokeCap.Round))
        drawCircle(Color(0xFF151517), w * .06f, Offset(w * .5f, h * .62f))
    }
}

@Composable
fun TrustDialog(fp: String, onTrust: () -> Unit, onCancel: () -> Unit) {
    val P = LocalPal.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(Modifier.testTag("trust_dialog").fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(P.sheet).padding(24.dp)) {
            Text("Trust this signer?", color = P.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Codes from this key will show as trusted on this phone.", color = P.sub, fontSize = 15.sp)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(P.sheetField).padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                Text(fp, color = P.text, fontSize = 17.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
            Spacer(Modifier.height(22.dp))
            PillButton("Trust", primary = true, modifier = Modifier.fillMaxWidth().testTag("trust_ok"), onClick = onTrust)
            Spacer(Modifier.height(4.dp))
            Text("Cancel", color = P.sub, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).clickable(onClick = onCancel).padding(vertical = 12.dp))
        }
    }
}
