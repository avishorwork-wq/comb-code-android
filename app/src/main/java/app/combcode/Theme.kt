package app.combcode

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

/** App palette. Dark is the original look; Light follows the system setting. The camera screen stays camera-dark in both. */
@Immutable
class Pal(
    val dark: Boolean, val bg: Color, val card: Color, val field: Color, val chipOff: Color, val thumb: Color, val btn: Color,
    val text: Color, val sub: Color, val sub2: Color, val border: Color, val borderSoft: Color,
    val pillBg: Color, val pillThumb: Color, val pillSel: Color, val pillOff: Color,
    val url: Color, val urlPath: Color, val accentText: Color, val good: Color, val bad: Color, val warn: Color,
    val sheet: Color, val sheetField: Color
)

val DarkPal = Pal(true, Color.Black, Color(0xFA0E0E10), Color(0xFF151517), Color(0xFF131315), Color(0xFF2C2C31), Color(0xFF2A2A2E),
    Color.White, Color(0xFF9FA0A8), Color(0xFF7C7D85), Color(0x2EFFFFFF), Color(0x14FFFFFF),
    Color(0xD0121214), Color.White, Color.Black, Color(0xFFB4B4BA),
    Color(0xFF8AB4F8), Color(0xFF8C93A6), Color(0xFF7CF5C0), Color(0xFF34D17A), Color(0xFFFF6B63), Color(0xFFFFB84D),
    Color(0xFF151517), Color(0xFF1B1B1E))

val LightPal = Pal(false, Color(0xFFF5F5F7), Color(0xFAFFFFFF), Color(0xFFE9E9EE), Color(0xFFE9E9EE), Color(0xFFD6D6DE), Color(0xFFE6E6EB),
    Color(0xFF111114), Color(0xFF5E5F68), Color(0xFF7A7B85), Color(0x1F000000), Color(0x12000000),
    Color(0xE8FFFFFF), Color(0xFF111114), Color.White, Color(0xFF6B6B73),
    Color(0xFF1A66D9), Color(0xFF6B7280), Color(0xFF0B8F5C), Color(0xFF1E9E5A), Color(0xFFD83A32), Color(0xFFB36B00),
    Color.White, Color(0xFFF0F0F4))

val LocalPal = compositionLocalOf { DarkPal }

@Composable
fun animatedPal(t: Pal): Pal {
    @Composable fun a(c: Color): Color { val v by animateColorAsState(c, tween(300), label = "pal"); return v }
    return Pal(t.dark, a(t.bg), a(t.card), a(t.field), a(t.chipOff), a(t.thumb), a(t.btn), a(t.text), a(t.sub), a(t.sub2), a(t.border), a(t.borderSoft),
        a(t.pillBg), a(t.pillThumb), a(t.pillSel), a(t.pillOff), a(t.url), a(t.urlPath), a(t.accentText), a(t.good), a(t.bad), a(t.warn), a(t.sheet), a(t.sheetField))
}
