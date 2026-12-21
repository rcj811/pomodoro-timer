package tw.rcj811.pomodoro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Notifications {
    const val CH_RUNNING = "running"
    const val CH_ALERT = "alert_v1"
    const val ID_RUNNING = 1
    const val ID_ALERT = 2

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RUNNING, "計時中", NotificationManager.IMPORTANCE_LOW).apply {
                description = "顯示番茄鐘倒數"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "時間到提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "專注／休息結束時的提醒"
                setSound(null, null)      // 聲音由 App 自己播放（才能控制音量）
                enableVibration(false)    // 震動由 App 自己處理
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun openAppIntent(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun action(ctx: Context, act: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, req,
            Intent(ctx, ActionReceiver::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun phaseColor(p: Phase): Int = when (p) {
        Phase.FOCUS -> Color.parseColor("#C9483B")
        Phase.SHORT_BREAK -> Color.parseColor("#2F8F83")
        Phase.LONG_BREAK -> Color.parseColor("#3E5FA8")
    }

    /** 計時中／暫停中的常駐通知。 */
    fun showOngoing(ctx: Context, st: TimerState, s: Settings) {
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val title = if (st.phase == Phase.FOCUS) "🍅 ${st.phase.label}中 · ${s.taskName}" else "☕ ${st.phase.label}中"
        val b = Notification.Builder(ctx, CH_RUNNING)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(phaseColor(st.phase))
            .setContentTitle(title)
            .setContentIntent(openAppIntent(ctx))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
        if (st.status == Status.RUNNING) {
            val end = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(st.endAt))
            b.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(st.endAt)
                .setShowWhen(true)
                .setContentText("預計 $end 結束")
                .addAction(Notification.Action.Builder(null, "暫停", action(ctx, ActionReceiver.PAUSE, 11)).build())
        } else {
            b.setShowWhen(false)
                .setContentText("已暫停，剩下 ${TimerEngine.format(st.remainingMs)}")
                .addAction(Notification.Action.Builder(null, "繼續", action(ctx, ActionReceiver.RESUME, 12)).build())
        }
        b.addAction(Notification.Action.Builder(null, "結束", action(ctx, ActionReceiver.RESET, 13)).build())
        ctx.getSystemService(NotificationManager::class.java).notify(ID_RUNNING, b.build())
    }

    fun cancelOngoing(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ID_RUNNING)
    }

    /** 時間到的提醒通知。ringing=true 時多一個「停止鈴聲」。 */
    fun buildAlert(ctx: Context, finished: Phase, text: String, ringing: Boolean, st: TimerState): Notification {
        ensureChannels(ctx)
        val title = if (finished == Phase.FOCUS) "🍅 ${finished.label}結束" else "⏰ ${finished.label}結束"
        val b = Notification.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(phaseColor(finished))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(ctx))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(!ringing)
            .setOngoing(ringing)
        if (ringing) {
            b.addAction(Notification.Action.Builder(null, "停止鈴聲", action(ctx, ActionReceiver.STOP_RING, 21)).build())
        }
        if (st.status == Status.IDLE) {
            b.addAction(Notification.Action.Builder(null, "開始${st.phase.label}", action(ctx, ActionReceiver.START_NEXT, 22)).build())
        }
        return b.build()
    }

    fun canPost(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
}
