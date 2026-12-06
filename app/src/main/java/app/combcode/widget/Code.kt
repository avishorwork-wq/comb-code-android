package app.combcode.widget

import android.content.Context
import android.graphics.*
import app.combcode.Native
import java.io.File

object Code {
    const val SIZE = 520   // long side of the widget bitmap; the bitmap has the code's own aspect so it fills the widget
    const val GRID = 20            // 20 x 20 = 400 cells swapped
    const val DEFAULT = "https://getcombcode.github.io/"

    class Rendered(val bmp: Bitmap, val cx: FloatArray, val cy: FloatArray, val rad: Float)
    private val SIZES = arrayOf(intArrayOf(21, 24), intArrayOf(29, 33), intArrayOf(41, 47), intArrayOf(57, 66), intArrayOf(81, 94), intArrayOf(113, 130))
    private const val S3 = 1.7320508075688772; private const val PQ = 5.196152422706632

    fun render(text: String): Bitmap? = renderCells(text)?.bmp

    /** Same picture as before, plus the exact hexagon cell centres (from the encoder's lattice: x = sqrt3 (i + .5 + .5 (j&1)), y = 1 + 1.5 j, radius 1). */
    fun renderCells(text: String): Rendered? = renderCells(text.take(1500).toByteArray(Charsets.UTF_8))

    fun renderCells(raw: ByteArray): Rendered? {
        val r = Native.encode(raw, -1, 1, 0, 12) ?: return null
        val cw = r[0]; val ch = r[1]
        val code = Bitmap.createBitmap(IntArray(cw * ch) { r[2 + it] or 0xFF000000.toInt() }, cw, ch, Bitmap.Config.ARGB_8888)
        val s = SIZE.toFloat() / maxOf(cw, ch)
        val w = Math.round(cw * s).toFloat(); val h = Math.round(ch * s).toFloat()
        val out = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val rr0 = 0.16f * minOf(w, h)   // rounded corners (transparent) so a square widget's rounded background shows through in every launcher
        val clip = android.graphics.Path().apply { addRoundRect(RectF(0f, 0f, w, h), rr0, rr0, android.graphics.Path.Direction.CW) }
        c.clipPath(clip); c.drawColor(Color.WHITE)
        c.drawBitmap(code, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        // find the lattice size whose implied pixel pitch agrees in width and height
        var best = -1; var bestErr = 1e9
        for (k in SIZES.indices) {
            val rw = cw / (S3 * (SIZES[k][0] + 0.5) + 2 * PQ); val rh = ch / (2 + 1.5 * (SIZES[k][1] - 1) + 2 * PQ)
            val e = Math.abs(rw - rh) / rw; if (e < bestErr) { bestErr = e; best = k }
        }
        val C = SIZES[best][0]; val R = SIZES[best][1]
        val rImg = cw / (S3 * (C + 0.5) + 2 * PQ)
        val cx = FloatArray(C * R); val cy = FloatArray(C * R)
        val ox = 0f; val oy = 0f
        for (j in 0 until R) for (i in 0 until C) {
            val x = S3 * (i + 0.5 + 0.5 * (j and 1)); val y = 1 + 1.5 * j
            cx[j * C + i] = (ox + (x + PQ) * rImg * s).toFloat(); cy[j * C + i] = (oy + (y + PQ) * rImg * s).toFloat()
        }
        return Rendered(out, cx, cy, (rImg * s).toFloat())
    }
    /** Each widget keeps its own picture; id 0 is the original single widget. */
    private fun f(ctx: Context, id: Int) = File(ctx.filesDir, if (id == 0) "current.png" else "widget_$id.png")
    fun load(ctx: Context, id: Int = 0): Bitmap = (if (f(ctx, id).exists()) BitmapFactory.decodeFile(f(ctx, id).path) else null)
        ?: (if (id != 0 && f(ctx, 0).exists()) BitmapFactory.decodeFile(f(ctx, 0).path) else null)
        ?: render(DEFAULT)!!.also { save(ctx, it, id) }
    fun save(ctx: Context, b: Bitmap, id: Int = 0) { f(ctx, id).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    fun delete(ctx: Context, id: Int) { f(ctx, id).delete() }
}
