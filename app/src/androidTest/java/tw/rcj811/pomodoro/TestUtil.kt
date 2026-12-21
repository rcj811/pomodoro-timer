package tw.rcj811.pomodoro

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileInputStream

object TestUtil {
    val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    fun waitFor(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return true
            Thread.sleep(100)
        }
        return cond()
    }

    fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return FileInputStream(pfd.fileDescriptor).use { it.readBytes().toString(Charsets.UTF_8) }
            .also { pfd.close() }
    }

    /** 截圖存到 /data/local/tmp，CI 會拉回來上傳。 */
    fun shot(name: String) {
        Thread.sleep(600)
        shell("screencap -p /data/local/tmp/pomo_$name.png")
    }

    fun cleanState() {
        AlarmService.stop(ctx)
        waitFor(5000) { !AlarmService.isRinging }
        TimerController.resetAll(ctx)
    }
}
