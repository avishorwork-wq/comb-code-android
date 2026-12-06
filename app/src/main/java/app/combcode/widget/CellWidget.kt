package app.combcode.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import app.combcode.R

class CellWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { for (id in ids) mgr.updateAppWidget(id, views(ctx, Code.load(ctx, id), id)) }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) { mgr.updateAppWidget(id, views(ctx, Code.load(ctx, id), id)) }
    override fun onDeleted(ctx: Context, ids: IntArray) { for (id in ids) WidgetStore.forget(ctx, id) }
    companion object {
        fun ids(ctx: Context): IntArray = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, CellWidget::class.java))
        private fun one(ctx: Context, layout: Int, b: Bitmap, wid: Int): RemoteViews {
            val rv = RemoteViews(ctx.packageName, layout); rv.setImageViewBitmap(R.id.img, b)
            val pi = PendingIntent.getActivity(ctx, wid, Intent(ctx, TapActivity::class.java).setData(android.net.Uri.parse("combcode://widget/$wid")).putExtra("wid", wid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            rv.setOnClickPendingIntent(R.id.root, pi); return rv
        }
        /** API 31+: the launcher picks the layout by the widget's real size (small below 110 dp). Older: one layout; the image scales with the widget either way. */
        fun views(ctx: Context, b: Bitmap, wid: Int = 0): RemoteViews =
            if (Build.VERSION.SDK_INT >= 31) RemoteViews(mapOf(SizeF(40f, 40f) to one(ctx, R.layout.widget_s, b, wid), SizeF(110f, 110f) to one(ctx, R.layout.widget, b, wid)))
            else one(ctx, R.layout.widget, b, wid)
        /** Updates one widget (id 0 = every widget, the original behaviour). */
        fun push(ctx: Context, b: Bitmap, wid: Int = 0) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in if (wid == 0) ids(ctx) else intArrayOf(wid)) mgr.updateAppWidget(id, views(ctx, b, id))   // full update: partial updates don't reach every size layout
        }
    }
}
