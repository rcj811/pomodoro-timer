package tw.rcj811.pomodoro

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundAlarmTest {

    @get:Rule
    val perm: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        else GrantPermissionRule.grant()

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private fun waitFor(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return true
            Thread.sleep(200)
        }
        return cond()
    }

    @Test
    fun alarmFiresWhileAppInBackground_andShowsCustomText() {
        val custom = "測試提醒文字ABC"
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 30, focusEndText = custom, autoNext = false))
        TimerController.resetAll(ctx)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(1500)
        assertTrue(TimerController.canExact(ctx))

        TimerController.start(ctx, overrideMs = 4000)
        assertEquals(Status.RUNNING, Store.state(ctx).status)

        // App 退到背景
        scenario.moveToState(Lifecycle.State.CREATED)

        val fired = waitFor(20_000) {
            val st = Store.state(ctx)
            st.status == Status.IDLE && st.phase == Phase.SHORT_BREAK && st.completedInCycle == 1
        }
        assertTrue("時間到後應自動進入短休息", fired)

        val nm = ctx.getSystemService(NotificationManager::class.java)
        val shown = waitFor(5_000) {
            nm.activeNotifications.any { n ->
                n.id == Notifications.ID_ALERT &&
                    n.notification.extras.getCharSequence("android.text")?.toString() == custom
            }
        }
        assertTrue("應顯示自訂的提醒文字", shown)
        scenario.close()
    }

    @Test
    fun pauseCancelsAlarm() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0))
        TimerController.resetAll(ctx)
        TimerController.start(ctx, overrideMs = 3000)
        TimerController.pause(ctx)
        Thread.sleep(6000)
        val st = Store.state(ctx)
        assertEquals(Status.PAUSED, st.status)
        assertEquals(Phase.FOCUS, st.phase)
        TimerController.resetAll(ctx)
    }
}
