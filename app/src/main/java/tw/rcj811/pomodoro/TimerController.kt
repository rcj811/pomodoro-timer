package tw.rcj811.pomodoro

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * 計時控制：狀態存在 SharedPreferences，時間到由系統 AlarmManager 叫醒，
 * 所以 App 被關掉、手機鎖屏、Doze 省電模式下都會準時提醒。
 */
object TimerController {

    private fun alarmIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 100,
            Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun canExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    private fun schedule(ctx: Context, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx)
        if (canExact(ctx)) {
            // setAlarmClock 是最可靠的方式：不受 Doze 影響
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, Notifications.openAppIntent(ctx)), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAlarm(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx))
    }

    /** 開始目前階段。overrideMs 只給測試用。 */
    fun start(ctx: Context, overrideMs: Long? = null) {
        val s = Store.settings(ctx)
        val st = Store.state(ctx)
        if (st.status == Status.RUNNING) return
        if (st.status == Status.PAUSED) { resume(ctx); return }
        val dur = overrideMs ?: TimerEngine.durationMs(st.phase, s)
        val ns = st.copy(status = Status.RUNNING, endAt = System.currentTimeMillis() + dur, remainingMs = 0L)
        Store.saveState(ctx, ns)
        schedule(ctx, ns.endAt)
        Notifications.showOngoing(ctx, ns, s)
    }

    fun pause(ctx: Context) {
        val st = Store.state(ctx)
        if (st.status != Status.RUNNING) return
        cancelAlarm(ctx)
        val rem = (st.endAt - System.currentTimeMillis()).coerceAtLeast(1000L)
        val ns = st.copy(status = Status.PAUSED, remainingMs = rem)
        Store.saveState(ctx, ns)
        Notifications.showOngoing(ctx, ns, Store.settings(ctx))
    }

    fun resume(ctx: Context) {
        val st = Store.state(ctx)
        if (st.status != Status.PAUSED) return
        val ns = st.copy(status = Status.RUNNING, endAt = System.currentTimeMillis() + st.remainingMs, remainingMs = 0L)
        Store.saveState(ctx, ns)
        schedule(ctx, ns.endAt)
        Notifications.showOngoing(ctx, ns, Store.settings(ctx))
    }

    /** 重設目前階段（回到該階段完整時間）。 */
    fun reset(ctx: Context) {
        cancelAlarm(ctx)
        val st = Store.state(ctx)
        Store.saveState(ctx, st.copy(status = Status.IDLE, endAt = 0L, remainingMs = 0L))
        Notifications.cancelOngoing(ctx)
    }

    /** 全部歸零：回到專注、輪數清空。 */
    fun resetAll(ctx: Context) {
        cancelAlarm(ctx)
        val st = Store.state(ctx)
        Store.saveState(ctx, st.copy(phase = Phase.FOCUS, status = Status.IDLE, endAt = 0L,
            remainingMs = 0L, completedInCycle = 0))
        Notifications.cancelOngoing(ctx)
    }

    fun skip(ctx: Context) {
        cancelAlarm(ctx)
        Store.saveState(ctx, TimerEngine.afterSkip(Store.state(ctx)))
        Notifications.cancelOngoing(ctx)
    }

    fun selectPhase(ctx: Context, p: Phase) {
        cancelAlarm(ctx)
        val st = Store.state(ctx)
        Store.saveState(ctx, st.copy(phase = p, status = Status.IDLE, endAt = 0L, remainingMs = 0L))
        Notifications.cancelOngoing(ctx)
    }

    /**
     * 鬧鐘響起時呼叫。回傳剛結束的階段；若不是有效的鬧鐘（已暫停、重設）回傳 null。
     */
    fun onAlarm(ctx: Context): Phase? {
        val st = Store.state(ctx)
        if (st.status != Status.RUNNING) return null
        if (System.currentTimeMillis() < st.endAt - 3000) {
            schedule(ctx, st.endAt) // 太早叫醒，重新排
            return null
        }
        val s = Store.settings(ctx)
        val finished = st.phase
        var ns = TimerEngine.afterFinish(st, s, Store.today())
        Store.saveState(ctx, ns)
        if (s.autoNext) {
            start(ctx)
            ns = Store.state(ctx)
        } else {
            Notifications.cancelOngoing(ctx)
        }
        return finished
    }

    /** 開機或更新 App 後，把還在跑的計時重新排回去。 */
    fun restore(ctx: Context) {
        val st = Store.state(ctx)
        if (st.status == Status.RUNNING) {
            val at = maxOf(st.endAt, System.currentTimeMillis() + 2000)
            schedule(ctx, at)
            Notifications.showOngoing(ctx, st, Store.settings(ctx))
        } else if (st.status == Status.PAUSED) {
            Notifications.showOngoing(ctx, st, Store.settings(ctx))
        }
    }
}
