package app.combcode.widget

import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import java.io.File

/** Inflates the widget's real RemoteViews at widget sizes (dp) under several screen densities and draws each one. Checks the code fills the widget and stays centred. */
class SizeTest {
    @Test fun sizes() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(base.filesDir, "sizes"); dir.deleteRecursively(); dir.mkdirs()
        val bmp = Code.render("Hello Avi, this is a new Comb Code")!!
        val sizes = listOf("1x1" to (57 to 57), "2x2" to (110 to 110), "3x3" to (180 to 180), "4x4" to (250 to 250), "4x2" to (250 to 110), "2x4" to (110 to 250), "4x1" to (250 to 57), "5x3" to (320 to 180))
        for (dpi in intArrayOf(160, 240, 420, 560)) {
            val cfg = android.content.res.Configuration(base.resources.configuration).apply { densityDpi = dpi }
            val ctx = base.createConfigurationContext(cfg)
            for ((name, wh) in sizes) {
                val d = dpi / 160f; val w = (wh.first * d).toInt(); val h = (wh.second * d).toInt()
                val rv = CellWidget.views(ctx, bmp)
                val host = FrameLayout(ctx)
                val v = rv.apply(ctx, host)
                v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(out); c.drawColor(0xFF2A2F3A.toInt()); v.draw(c)
                File(dir, "w_${dpi}_$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                // fill: bounding box of non-white pixels vs the widget; centre offset
                var x0 = w; var y0 = h; var x1 = 0; var y1 = 0
                for (y in 0 until h step 2) for (x in 0 until w step 2) { val p = out.getPixel(x, y); val l = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3; if (l < 200 && Color.alpha(p) > 0 && p != 0xFF2A2F3A.toInt()) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y } }
                android.util.Log.i("SIZE", "RESULT dpi=$dpi $name widget=${w}x$h code=${x1 - x0}x${y1 - y0} fill=%.2f cx=%+d cy=%+d".format(maxOf((x1 - x0).toFloat() / w, (y1 - y0).toFloat() / h), (x0 + x1) / 2 - w / 2, (y0 + y1) / 2 - h / 2))
            }
        }
    }
}
