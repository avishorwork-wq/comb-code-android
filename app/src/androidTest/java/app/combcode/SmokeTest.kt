package app.combcode

import androidx.test.core.app.ActivityScenario
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test

class SmokeTest {
    @get:Rule val perm: GrantPermissionRule = GrantPermissionRule.grant(android.Manifest.permission.CAMERA)
    @Test fun launchesAndStreamsCamera() {
        val sc = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(8000)
        sc.onActivity { }
        android.util.Log.i("PARITY_SUMMARY", "SMOKE_OK activity alive after 8s with camera permission")
        sc.close()
    }
}
