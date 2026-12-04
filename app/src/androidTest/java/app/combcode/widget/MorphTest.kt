package app.combcode.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import java.io.File

class MorphTest {
    @Test fun morph() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val d = File(ctx.filesDir, "frames"); d.deleteRecursively(); d.mkdirs()
        File(ctx.filesDir, "current.png").delete()
        val ok = Morph.run(ctx, "Hello Avi, this is a new Comb Code", d)
        android.util.Log.i("CELL", "morph ok=$ok frames=${d.list()?.size}")
        File(d, "final.png").outputStream().use { Code.load(ctx).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        Code.render(Code.DEFAULT)!!.let { File(d, "start.png").outputStream().use { o -> it.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
    }
}
