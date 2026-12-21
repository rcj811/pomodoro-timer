package tw.rcj811.pomodoro

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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

@RunWith(AndroidJUnit4::class)
class UiFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule
    val perm: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        else GrantPermissionRule.grant()

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun setUp() {
        TestUtil.cleanState()
        Store.saveSettings(ctx, Settings())
        Store.saveState(ctx, TimerState())
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After fun tearDown() {
        scenario?.close()
        TestUtil.cleanState()
        Store.saveSettings(ctx, Settings())
    }

    private fun waitText(t: String) = compose.waitUntil(5000) {
        compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    }

    /** 「重設／跳過」不能被導覽列遮住。 */
    private fun assertBottomButtonsFullyVisible() {
        var limit = 0f
        scenario!!.onActivity { act ->
            val v = act.window.decorView
            @Suppress("DEPRECATION")
            val nav = v.rootWindowInsets?.systemWindowInsetBottom ?: 0
            limit = (v.height - nav).toFloat()
        }
        for (t in listOf("重設", "跳過")) {
            val b = compose.onNodeWithText(t).fetchSemanticsNode().boundsInWindow
            assertTrue("「$t」底部 ${b.bottom} 超出可視範圍 $limit", b.bottom <= limit + 1f)
        }
    }

    @Test
    fun mainButtons_startPauseResumeReset() {
        waitText("25:00")
        compose.onNodeWithText("開始專注").assertIsDisplayed()
        assertBottomButtonsFullyVisible()
        TestUtil.shot("01_main_idle")

        compose.onNodeWithText("開始專注").performClick()
        waitText("暫停")
        assertEquals(Status.RUNNING, Store.state(ctx).status)
        compose.onNodeWithText("進行中").assertIsDisplayed()
        Thread.sleep(1500)
        TestUtil.shot("02_main_running")

        compose.onNodeWithText("暫停").performClick()
        waitText("繼續")
        assertEquals(Status.PAUSED, Store.state(ctx).status)

        compose.onNodeWithText("繼續").performClick()
        waitText("暫停")
        compose.onNodeWithText("重設").performClick()
        waitText("開始專注")
        compose.onNodeWithText("25:00").assertIsDisplayed()
        assertEquals(Status.IDLE, Store.state(ctx).status)
    }

    @Test
    fun phaseTabs_andSkip() {
        waitText("25:00")
        compose.onNodeWithText("短休息").performClick()
        waitText("05:00")
        compose.onNodeWithText("開始短休息").assertIsDisplayed()
        TestUtil.shot("06_short_break")
        compose.onNodeWithText("長休息").performClick()
        waitText("15:00")
        TestUtil.shot("07_long_break")
        compose.onNodeWithText("跳過").performClick()
        waitText("25:00")
        assertEquals(Phase.FOCUS, Store.state(ctx).phase)
    }

    @Test
    fun settings_changeTime_andTaskName_reflectOnMain() {
        waitText("25:00")
        compose.onNodeWithContentDescription("設定").performClick()
        waitText("⏱ 時間（分鐘）")
        TestUtil.shot("03_settings_top")

        compose.onAllNodesWithText("+")[0].performClick()   // 專注 +1
        compose.onNodeWithText("26 分").assertIsDisplayed()

        compose.onNode(hasSetTextAction() and hasText("專注工作")).performTextReplacement("寫報告")
        compose.onNodeWithText("番茄鐘 v${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
        TestUtil.shot("04_settings_bottom")

        compose.onNodeWithContentDescription("返回").performClick()
        waitText("26:00")
        compose.onNodeWithText("寫報告").assertIsDisplayed()
        assertEquals(26, Store.settings(ctx).focusMin)
        assertEquals("寫報告", Store.settings(ctx).taskName)
    }

    @Test
    fun settings_volumePreview_doesNotCrash() {
        waitText("25:00")
        compose.onNodeWithContentDescription("設定").performClick()
        compose.onNodeWithText("試聽").performScrollTo().performClick()
        waitText("停止")
        compose.onNodeWithText("停止").performClick()
        waitText("試聽")
    }
}
