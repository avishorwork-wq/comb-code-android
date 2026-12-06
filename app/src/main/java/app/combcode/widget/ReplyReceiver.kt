package app.combcode.widget

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.util.Log
import androidx.core.app.RemoteInput
import java.io.File
import java.util.Random

class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("text")?.toString()?.trim().orEmpty()
        val wid = i.getIntExtra("wid", 0)
        val pr = goAsync()
        run {   // replace the "sending" state with a bare silent one so SystemUI releases the row, then cancel
            val nm0 = ctx.getSystemService(NotificationManager::class.java)
            val n0 = androidx.core.app.NotificationCompat.Builder(ctx, TapActivity.CH).setSmallIcon(app.combcode.R.drawable.ic_stat_comb)
                .setOnlyAlertOnce(true).setSilent(true).setTimeoutAfter(300L).build()
            nm0.notify(TapActivity.ID + wid, n0)
        }
        Thread {
            try { if (text.isNotEmpty()) Morph.run(ctx, text, null, wid) } finally {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                for (k in 0 until 4) { nm.cancel(TapActivity.ID + wid); Thread.sleep(500) }   // the notification goes away, no follow-up (repeated: the system re-posts the "sending" state)
                pr.finish()
            }
        }.start()
    }
}

object Morph {
    const val STEPS = 20; const val STEP_MS = 50L   // ~1 s total
    fun run(ctx: Context, text: String, dump: File? = null, wid: Int = 0): Boolean {
        val old = Code.load(ctx, wid); val nw = Code.renderCells(WidgetStore.payload(ctx, wid, text)) ?: return false
        val new = nw.bmp; val total = nw.cx.size
        val order = (0 until total).shuffled(Random(text.hashCode().toLong()))
        val cur = Bitmap.createBitmap(new.width, new.height, Bitmap.Config.ARGB_8888); val cv = Canvas(cur)
        cv.drawBitmap(old, null, android.graphics.RectF(0f, 0f, new.width.toFloat(), new.height.toFloat()), null)   // old code stretched to the new code's aspect
        val per = (total + STEPS - 1) / STEPS
        val hex = android.graphics.Path()
        val t0 = SystemClock.elapsedRealtime()
        var done = 0
        for (s in 1..STEPS) {
            val from = (s - 1) * per; val to = minOf(total, s * per)
            for (k in from until to) {
                val c = order[k]; val x = nw.cx[c]; val y = nw.cy[c]; val rr = nw.rad * 1.02f
                hex.rewind()
                for (v in 0 until 6) { val a = Math.toRadians(30.0 + 60.0 * v); val px = x + rr * Math.cos(a).toFloat(); val py = y + rr * Math.sin(a).toFloat(); if (v == 0) hex.moveTo(px, py) else hex.lineTo(px, py) }
                hex.close()
                cv.save(); cv.clipPath(hex); cv.drawBitmap(new, 0f, 0f, null); cv.restore()
            }
            done = to
            CellWidget.push(ctx, cur, wid)
            val t = SystemClock.elapsedRealtime() - t0
            Log.i("CELL", "step=$s t=${t}ms cellsChanged=${to - from} total=$done of $total")
            dump?.let { d -> File(d, "f_%02d.png".format(s)).outputStream().use { cur.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            val wait = s * STEP_MS - (SystemClock.elapsedRealtime() - t0); if (wait > 0) Thread.sleep(wait)
        }
        Code.save(ctx, new, wid); CellWidget.push(ctx, new, wid)
        Log.i("CELL", "done total=${SystemClock.elapsedRealtime() - t0}ms")
        return true
    }
}
