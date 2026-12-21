package tw.rcj811.pomodoro

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat

/** 時間到時響鈴的前景服務（App 在背景、被滑掉也能響）。 */
class AlarmService : Service() {

    companion object {
        const val EXTRA_PHASE = "phase"
        const val ACTION_STOP = "tw.rcj811.pomodoro.STOP_RING"

        /** 目前是否正在以前景服務響鈴（給畫面與測試查看）。 */
        @Volatile var isRinging = false
            private set

        fun ring(ctx: Context, finished: Phase) {
            val i = Intent(ctx, AlarmService::class.java).putExtra(EXTRA_PHASE, finished.name)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            try {
                ctx.startService(Intent(ctx, AlarmService::class.java).setAction(ACTION_STOP))
            } catch (_: Exception) {
                ctx.getSystemService(NotificationManager::class.java).cancel(Notifications.ID_ALERT)
            }
        }
    }

    private var ringer: Ringer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var finished: Phase = Phase.FOCUS
    private var text: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (ringer == null) { stopSelf(); return START_NOT_STICKY }
            finishRinging()
            return START_NOT_STICKY
        }
        val s = Store.settings(this)
        finished = runCatching { Phase.valueOf(intent?.getStringExtra(EXTRA_PHASE) ?: "") }.getOrDefault(Phase.FOCUS)
        text = if (finished == Phase.FOCUS) s.focusEndText else s.breakEndText

        val notif = Notifications.buildAlert(this, finished, text, ringing = true, st = Store.state(this))
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        try {
            ServiceCompat.startForeground(this, Notifications.ID_ALERT, notif, type)
        } catch (e: Exception) {
            // 萬一系統不允許前景服務，至少留下通知
            getSystemService(NotificationManager::class.java).notify(Notifications.ID_ALERT,
                Notifications.buildAlert(this, finished, text, ringing = false, st = Store.state(this)))
            stopSelf()
            return START_NOT_STICKY
        }

        isRinging = true
        val pm = getSystemService(PowerManager::class.java)
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pomodoro:ring").apply {
            acquire((s.ringSeconds + 15) * 1000L)
        }

        ringer?.stop()
        ringer = Ringer(this).also { it.start(s, if (s.speak) text else null) }
        handler.removeCallbacksAndMessages(null)
        val extra = if (s.speak) 6 else 0
        handler.postDelayed({ finishRinging() }, (s.ringSeconds.coerceIn(3, 120) + extra) * 1000L)
        return START_NOT_STICKY
    }

    private fun finishRinging() {
        isRinging = false
        handler.removeCallbacksAndMessages(null)
        ringer?.stop()
        ringer = null
        // 留下一則可滑掉的提醒通知
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_ALERT,
            Notifications.buildAlert(this, finished, text, ringing = false, st = Store.state(this)))
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        stopSelf()
    }

    override fun onDestroy() {
        isRinging = false
        handler.removeCallbacksAndMessages(null)
        ringer?.stop()
        ringer = null
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
