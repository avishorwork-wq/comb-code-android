package app.combcode

import android.util.Log
import org.junit.Test

class TuneTest {
    @Test fun configIsClampedAndSafe() {
        val d = TuneConfig.get("satGlare")
        val bad = TuneConfig.apply("not json")
        val n = TuneConfig.apply("""{"satGlare":9,"evMs":1,"focusMs":"x","zoomMax":99,"evil":5}""")
        Log.i("TUNE", "RESULT default=$d badApplied=$bad applied=$n sat=${TuneConfig.get("satGlare")} ev=${TuneConfig.get("evMs")} focus=${TuneConfig.get("focusMs")} zoom=${TuneConfig.get("zoomMax")}")
        assert(bad == 0 && TuneConfig.get("satGlare") == 0.30f && TuneConfig.get("evMs") == 150f && TuneConfig.get("zoomMax") == 6f)
        TuneConfig.apply("""{"satGlare":0.06,"evMs":450,"zoomMax":4,"focusMs":1800}""")
    }
}
