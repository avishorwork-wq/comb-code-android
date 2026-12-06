package app.combcode.widget

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput

/** Invisible. Opened by the widget tap: posts the heads-up reply notification and closes. */
class TapActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else { post(this, intent.getIntExtra("wid", 0)); finish() }
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) post(this, intent.getIntExtra("wid", 0)); finish() }
    override fun finish() { super.finish(); overridePendingTransition(0, 0) }

    companion object {
        const val CH = "ask"; const val ID = 1
        fun post(ctx: Context, wid: Int = 0) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH, "Widget prompt", NotificationManager.IMPORTANCE_HIGH))
            val ri = RemoteInput.Builder("text").setLabel("Type what you want the code to say").build()
            val pi = PendingIntent.getBroadcast(ctx, 1000 + wid, Intent(ctx, ReplyReceiver::class.java).setData(android.net.Uri.parse("combcode://reply/$wid")).putExtra("wid", wid), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val act = NotificationCompat.Action.Builder(app.combcode.R.drawable.ic_stat_comb, "Type", pi).addRemoteInput(ri).setAllowGeneratedReplies(false).build()
            val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(app.combcode.R.drawable.ic_stat_comb)
                .setContentTitle(when (WidgetStore.mode(ctx, wid)) { WidgetStore.SIGNED -> "What should the signed code say?"; WidgetStore.LOCKED -> "What should the secured code say?"; WidgetStore.BOTH -> "What should the secured, signed code say?"; else -> "What should the code say?" }).setContentText("Tap Type and enter your text")
                .setPriority(NotificationCompat.PRIORITY_HIGH).setDefaults(NotificationCompat.DEFAULT_ALL).setTimeoutAfter(5 * 60_000L)
                .addAction(act).build()
            nm.notify(ID + wid, n)
        }
    }
}
