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
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { for (id in ids) mgr.updateAppWidget(id, views(ctx, Code.load(ctx))) }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) { mgr.updateAppWidget(id, views(ctx, Code.load(ctx))) }
    companion object {
        fun ids(ctx: Context): IntArray = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, CellWidget::class.java))
        private fun one(ctx: Context, layout: Int, b: Bitmap): RemoteViews {
            val rv = RemoteViews(ctx.packageName, layout); rv.setImageViewBitmap(R.id.img, b)
            val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, TapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            rv.setOnClickPendingIntent(R.id.root, pi); return rv
        }
        /** API 31+: the launcher picks the layout by the widget's real size (small below 110 dp). Older: one layout; the image scales with the widget either way. */
        fun views(ctx: Context, b: Bitmap): RemoteViews =
            if (Build.VERSION.SDK_INT >= 31) RemoteViews(mapOf(SizeF(40f, 40f) to one(ctx, R.layout.widget_s, b), SizeF(110f, 110f) to one(ctx, R.layout.widget, b)))
            else one(ctx, R.layout.widget, b)
        fun push(ctx: Context, b: Bitmap) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in ids(ctx)) mgr.updateAppWidget(id, views(ctx, b))   // full update: partial updates don't reach every size layout
        }
    }
}
