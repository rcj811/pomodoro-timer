package tw.rcj811.pomodoro

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Store {
    private fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("pomodoro", Context.MODE_PRIVATE)

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun settings(ctx: Context): Settings {
        val p = sp(ctx)
        val d = Settings()
        return Settings(
            focusMin = p.getInt("focusMin", d.focusMin),
            shortMin = p.getInt("shortMin", d.shortMin),
            longMin = p.getInt("longMin", d.longMin),
            rounds = p.getInt("rounds", d.rounds),
            volume = p.getInt("volume", d.volume),
            ringSeconds = p.getInt("ringSeconds", d.ringSeconds),
            vibrate = p.getBoolean("vibrate", d.vibrate),
            speak = p.getBoolean("speak", d.speak),
            autoNext = p.getBoolean("autoNext", d.autoNext),
            ringtoneUri = p.getString("ringtoneUri", null),
            ringtoneName = p.getString("ringtoneName", d.ringtoneName) ?: d.ringtoneName,
            taskName = p.getString("taskName", d.taskName) ?: d.taskName,
            focusEndText = p.getString("focusEndText", d.focusEndText) ?: d.focusEndText,
            breakEndText = p.getString("breakEndText", d.breakEndText) ?: d.breakEndText,
        )
    }

    fun saveSettings(ctx: Context, s: Settings) {
        sp(ctx).edit()
            .putInt("focusMin", s.focusMin)
            .putInt("shortMin", s.shortMin)
            .putInt("longMin", s.longMin)
            .putInt("rounds", s.rounds)
            .putInt("volume", s.volume)
            .putInt("ringSeconds", s.ringSeconds)
            .putBoolean("vibrate", s.vibrate)
            .putBoolean("speak", s.speak)
            .putBoolean("autoNext", s.autoNext)
            .putString("ringtoneUri", s.ringtoneUri)
            .putString("ringtoneName", s.ringtoneName)
            .putString("taskName", s.taskName)
            .putString("focusEndText", s.focusEndText)
            .putString("breakEndText", s.breakEndText)
            .apply()
    }

    fun state(ctx: Context): TimerState {
        val p = sp(ctx)
        return TimerState(
            phase = runCatching { Phase.valueOf(p.getString("phase", "FOCUS")!!) }.getOrDefault(Phase.FOCUS),
            status = runCatching { Status.valueOf(p.getString("status", "IDLE")!!) }.getOrDefault(Status.IDLE),
            endAt = p.getLong("endAt", 0L),
            remainingMs = p.getLong("remainingMs", 0L),
            completedInCycle = p.getInt("completedInCycle", 0),
            todayCount = p.getInt("todayCount", 0),
            todayKey = p.getString("todayKey", "") ?: "",
        )
    }

    /** 用 commit()，確保廣播接收器結束前就寫入磁碟。 */
    fun saveState(ctx: Context, st: TimerState) {
        sp(ctx).edit()
            .putString("phase", st.phase.name)
            .putString("status", st.status.name)
            .putLong("endAt", st.endAt)
            .putLong("remainingMs", st.remainingMs)
            .putInt("completedInCycle", st.completedInCycle)
            .putInt("todayCount", st.todayCount)
            .putString("todayKey", st.todayKey)
            .commit()
    }
}
