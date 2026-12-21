package tw.rcj811.pomodoro

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 系統鬧鐘到點 → 更新狀態 → 響鈴。 */
class AlarmReceiver : BroadcastReceiver() {
    companion object { const val ACTION_FIRE = "tw.rcj811.pomodoro.FIRE" }

    override fun onReceive(ctx: Context, intent: Intent) {
        val finished = TimerController.onAlarm(ctx) ?: return
        try {
            AlarmService.ring(ctx, finished)
        } catch (e: Exception) {
            val s = Store.settings(ctx)
            val text = if (finished == Phase.FOCUS) s.focusEndText else s.breakEndText
            ctx.getSystemService(NotificationManager::class.java).notify(
                Notifications.ID_ALERT,
                Notifications.buildAlert(ctx, finished, text, ringing = false, st = Store.state(ctx))
            )
        }
    }
}

/** 通知列上的按鈕。 */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val PAUSE = "tw.rcj811.pomodoro.PAUSE"
        const val RESUME = "tw.rcj811.pomodoro.RESUME"
        const val RESET = "tw.rcj811.pomodoro.RESET"
        const val STOP_RING = "tw.rcj811.pomodoro.STOP"
        const val START_NEXT = "tw.rcj811.pomodoro.START_NEXT"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            PAUSE -> TimerController.pause(ctx)
            RESUME -> TimerController.resume(ctx)
            RESET -> TimerController.reset(ctx)
            STOP_RING -> AlarmService.stop(ctx)
            START_NEXT -> {
                AlarmService.stop(ctx)
                ctx.getSystemService(NotificationManager::class.java).cancel(Notifications.ID_ALERT)
                TimerController.start(ctx)
            }
        }
    }
}

/** 開機／App 更新後恢復計時。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        TimerController.restore(ctx)
    }
}
