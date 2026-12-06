package app.combcode.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*

/** Opens when a widget is placed: choose how that widget's codes are protected. */
class WidgetSetup : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val dp = resources.displayMetrics.density
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((24 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt()) }
        col.addView(TextView(this).apply { text = "This widget's codes"; textSize = 20f })
        val g = RadioGroup(this)
        val opts = listOf(WidgetStore.PLAIN to "Plain", WidgetStore.SIGNED to "Signed by this device", WidgetStore.LOCKED to "Secured with a password", WidgetStore.BOTH to "Secured and signed")
        opts.forEachIndexed { i, o -> g.addView(RadioButton(this).apply { text = o.second; this.id = 100 + i }) }
        g.check(100)
        col.addView(g)
        val pw = EditText(this).apply { hint = "Password"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; visibility = View.GONE }
        col.addView(pw)
        g.setOnCheckedChangeListener { _, c -> val m = opts[c - 100].first; pw.visibility = if (m == WidgetStore.LOCKED || m == WidgetStore.BOTH) View.VISIBLE else View.GONE }
        val ok = Button(this).apply { text = "Add widget" }
        col.addView(ok)
        ok.setOnClickListener {
            val m = opts[g.checkedRadioButtonId - 100].first
            val needPw = m == WidgetStore.LOCKED || m == WidgetStore.BOTH
            if (needPw && pw.text.isEmpty()) { pw.error = "Enter a password"; return@setOnClickListener }
            ok.isEnabled = false
            WidgetStore.set(this, id, m, pw.text.toString())
            Thread {
                val r = Code.renderCells(WidgetStore.payload(this, id, Code.DEFAULT))
                if (r != null) { Code.save(this, r.bmp, id); CellWidget.push(this, r.bmp, id) }
                runOnUiThread { setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish() }
            }.start()
        }
        setContentView(ScrollView(this).apply { addView(col) })
    }
}
