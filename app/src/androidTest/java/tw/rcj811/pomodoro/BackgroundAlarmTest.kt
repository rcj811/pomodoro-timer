package tw.rcj811.pomodoro

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tw.rcj811.pomodoro.TestUtil.ctx
import tw.rcj811.pomodoro.TestUtil.waitFor

@RunWith(AndroidJUnit4::class)
class BackgroundAlarmTest {

    @get:Rule
    val perm: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        else GrantPermissionRule.grant()

    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    @Before fun setUp() { TestUtil.cleanState(); nm.cancelAll() }
    @After fun tearDown() { TestUtil.cleanState() }

    private fun alertText(): String? = nm.activeNotifications
        .firstOrNull { it.id == Notifications.ID_ALERT }
        ?.notification?.extras?.getCharSequence("android.text")?.toString()

    @Test
    fun alarmFiresInBackground_ringsViaForegroundService_showsCustomText() {
        val custom = "測試提醒文字ABC"
        Store.saveSettings(ctx, Settings(ringSeconds = 4, volume = 30, focusEndText = custom))

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(1500)
        assertTrue("應能排準時鬧鐘", TimerController.canExact(ctx))

        TimerController.start(ctx, overrideMs = 4000)
        assertEquals(Status.RUNNING, Store.state(ctx).status)
        assertTrue("計時中應有常駐通知", waitFor(3000) {
            nm.activeNotifications.any { it.id == Notifications.ID_RUNNING } })

        scenario.moveToState(Lifecycle.State.CREATED) // App 退到背景

        assertTrue("時間到應以前景服務響鈴", waitFor(20_000) { AlarmService.isRinging })
        val st = Store.state(ctx)
        assertEquals(Status.IDLE, st.status)
        assertEquals(Phase.SHORT_BREAK, st.phase)
        assertEquals(1, st.completedInCycle)
        assertEquals(1, st.todayCount)
        assertTrue("提醒通知應顯示自訂文字", waitFor(5000) { alertText() == custom })
        assertTrue("時間到後常駐倒數通知應消失", waitFor(3000) {
            nm.activeNotifications.none { it.id == Notifications.ID_RUNNING } })

        TestUtil.shell("cmd statusbar expand-notifications")
        Thread.sleep(2000)
        TestUtil.shot("05_alert_notification")
        TestUtil.shell("cmd statusbar collapse")

        // 響鈴長度到了要自動停，提醒通知要留著
        assertTrue("應依設定秒數自動停止", waitFor(10_000) { !AlarmService.isRinging })
        assertTrue("停止後提醒通知仍保留", waitFor(3000) { alertText() == custom })
        scenario.close()
    }

    @Test
    fun breakEnd_usesBreakText() {
        val custom = "休息完囉XYZ"
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0, breakEndText = custom))
        TimerController.selectPhase(ctx, Phase.SHORT_BREAK)
        TimerController.start(ctx, overrideMs = 2500)
        assertTrue(waitFor(15_000) { Store.state(ctx).phase == Phase.FOCUS && Store.state(ctx).status == Status.IDLE })
        assertTrue(waitFor(5000) { alertText() == custom })
    }

    @Test
    fun stopRingButton_stopsImmediately() {
        Store.saveSettings(ctx, Settings(ringSeconds = 60, volume = 20))
        TimerController.start(ctx, overrideMs = 2500)
        assertTrue(waitFor(15_000) { AlarmService.isRinging })
        ActionReceiver().onReceive(ctx, Intent(ActionReceiver.STOP_RING))
        assertTrue("按停止鈴聲後應立刻停", waitFor(3000) { !AlarmService.isRinging })
    }

    @Test
    fun ringAndStopAtSameMoment_doesNotCrash() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0))
        repeat(5) {
            AlarmService.ring(ctx, Phase.FOCUS)
            AlarmService.stop(ctx)          // 幾乎同時按停止
            Thread.sleep(50)
            AlarmService.ring(ctx, Phase.SHORT_BREAK)
            Thread.sleep(300)
            AlarmService.stop(ctx)
        }
        Thread.sleep(12_000)                // 若會閃退，這段時間內就會發生
        assertTrue(waitFor(10_000) { !AlarmService.isRinging })
    }

    @Test
    fun autoNext_startsNextPhaseAutomatically() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0, autoNext = true))
        TimerController.start(ctx, overrideMs = 2500)
        assertTrue("應自動開始短休息", waitFor(15_000) {
            val s = Store.state(ctx); s.phase == Phase.SHORT_BREAK && s.status == Status.RUNNING })
        val st = Store.state(ctx)
        val left = st.endAt - System.currentTimeMillis()
        assertTrue("短休息應約 5 分鐘，實際 $left", left in 280_000L..300_000L)
    }

    @Test
    fun longBreak_afterConfiguredRounds() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0, rounds = 2))
        Store.saveState(ctx, Store.state(ctx).copy(completedInCycle = 1))
        TimerController.start(ctx, overrideMs = 2500)
        assertTrue(waitFor(15_000) { Store.state(ctx).phase == Phase.LONG_BREAK })
    }

    @Test
    fun pause_cancelsAlarm_resumeKeepsRemaining() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0))
        TimerController.start(ctx, overrideMs = 3000)
        TimerController.pause(ctx)
        Thread.sleep(5000)
        var st = Store.state(ctx)
        assertEquals(Status.PAUSED, st.status)
        assertEquals(Phase.FOCUS, st.phase)
        assertTrue(st.remainingMs in 1000L..3000L)
        TimerController.resume(ctx)
        assertTrue("繼續後應照剩餘時間響", waitFor(10_000) { Store.state(ctx).phase == Phase.SHORT_BREAK })
    }

    @Test
    fun notificationButtons_pauseResumeReset() {
        Store.saveSettings(ctx, Settings())
        TimerController.start(ctx)
        val r = ActionReceiver()
        r.onReceive(ctx, Intent(ActionReceiver.PAUSE))
        assertEquals(Status.PAUSED, Store.state(ctx).status)
        r.onReceive(ctx, Intent(ActionReceiver.RESUME))
        assertEquals(Status.RUNNING, Store.state(ctx).status)
        r.onReceive(ctx, Intent(ActionReceiver.RESET))
        assertEquals(Status.IDLE, Store.state(ctx).status)
        assertTrue(waitFor(3000) { nm.activeNotifications.none { it.id == Notifications.ID_RUNNING } })
    }

    @Test
    fun restoreAfterReboot_reschedules() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 0))
        TimerController.start(ctx, overrideMs = 60_000)
        // 模擬開機：狀態還是 RUNNING 但時間早就過了
        Store.saveState(ctx, Store.state(ctx).copy(endAt = System.currentTimeMillis() - 1000))
        BootReceiver().onReceive(ctx, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue("開機後應補響", waitFor(15_000) { Store.state(ctx).phase == Phase.SHORT_BREAK })
    }

    @Test
    fun speak_doesNotCrash_andStops() {
        Store.saveSettings(ctx, Settings(ringSeconds = 3, volume = 20, speak = true))
        TimerController.start(ctx, overrideMs = 2500)
        assertTrue(waitFor(15_000) { AlarmService.isRinging })
        assertTrue("語音模式也要能自己停", waitFor(25_000) { !AlarmService.isRinging })
    }

    @Test
    fun ringer_appliesVolume_thenRestores() {
        val am = ctx.getSystemService(AudioManager::class.java)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        am.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0)
        val before = am.getStreamVolume(AudioManager.STREAM_ALARM)

        for (v in listOf(100, 50)) {
            val ringer = Ringer(ctx)
            ringer.start(Settings(volume = v, vibrate = false), null)
            assertEquals("音量 $v%", TimerEngine.volumeToIndex(v, max), am.getStreamVolume(AudioManager.STREAM_ALARM))
            ringer.stop()
            assertEquals("停止後應還原", before, am.getStreamVolume(AudioManager.STREAM_ALARM))
        }
    }
}
