package tw.rcj811.pomodoro

/** 純邏輯（不依賴 Android），方便單元測試。 */
enum class Phase(val label: String) {
    FOCUS("專注"),
    SHORT_BREAK("短休息"),
    LONG_BREAK("長休息");
}

enum class Status { IDLE, RUNNING, PAUSED }

data class Settings(
    val focusMin: Int = 25,
    val shortMin: Int = 5,
    val longMin: Int = 15,
    val rounds: Int = 4,
    val volume: Int = 70,          // 0..100，響鈴時鬧鐘音量
    val ringSeconds: Int = 10,     // 響鈴長度
    val vibrate: Boolean = true,
    val speak: Boolean = false,    // 用語音念出提醒文字
    val autoNext: Boolean = false, // 自動開始下一段
    val ringtoneUri: String? = null,
    val ringtoneName: String = "預設鬧鐘鈴聲",
    val taskName: String = "專注工作",
    val focusEndText: String = "專注時間結束！起來動一動、喝口水吧 🍅",
    val breakEndText: String = "休息結束，準備開始下一輪專注！",
)

data class TimerState(
    val phase: Phase = Phase.FOCUS,
    val status: Status = Status.IDLE,
    val endAt: Long = 0L,
    val remainingMs: Long = 0L,
    val completedInCycle: Int = 0, // 這一輪（到長休息前）已完成幾個番茄
    val todayCount: Int = 0,
    val todayKey: String = "",
)

object TimerEngine {
    const val MAX_MIN = 180

    fun clampMin(v: Int) = v.coerceIn(1, MAX_MIN)

    fun durationMs(phase: Phase, s: Settings): Long = 60_000L * when (phase) {
        Phase.FOCUS -> clampMin(s.focusMin)
        Phase.SHORT_BREAK -> clampMin(s.shortMin)
        Phase.LONG_BREAK -> clampMin(s.longMin)
    }

    /** 某階段「完成」後的新狀態（尚未決定是否自動開始）。 */
    fun afterFinish(st: TimerState, s: Settings, today: String): TimerState {
        val rounds = s.rounds.coerceIn(1, 12)
        var cycle = st.completedInCycle
        var todayCount = if (st.todayKey == today) st.todayCount else 0
        val next: Phase
        if (st.phase == Phase.FOCUS) {
            cycle += 1
            todayCount += 1
            next = if (cycle >= rounds) Phase.LONG_BREAK else Phase.SHORT_BREAK
        } else {
            if (st.phase == Phase.LONG_BREAK) cycle = 0
            next = Phase.FOCUS
        }
        return st.copy(
            phase = next, status = Status.IDLE, endAt = 0L, remainingMs = 0L,
            completedInCycle = cycle, todayCount = todayCount, todayKey = today,
        )
    }

    /** 跳過目前階段（不算完成）。 */
    fun afterSkip(st: TimerState): TimerState {
        val next = if (st.phase == Phase.FOCUS) Phase.SHORT_BREAK else Phase.FOCUS
        val cycle = if (st.phase == Phase.LONG_BREAK) 0 else st.completedInCycle
        return st.copy(phase = next, status = Status.IDLE, endAt = 0L, remainingMs = 0L,
            completedInCycle = cycle)
    }

    fun remaining(st: TimerState, s: Settings, now: Long): Long = when (st.status) {
        Status.RUNNING -> (st.endAt - now).coerceAtLeast(0L)
        Status.PAUSED -> st.remainingMs
        Status.IDLE -> durationMs(st.phase, s)
    }

    fun format(ms: Long): String {
        val totalSec = (ms + 999) / 1000
        val m = totalSec / 60
        val sec = totalSec % 60
        return "%02d:%02d".format(m, sec)
    }

    /** 0..100 的音量換算成系統鬧鐘音量階。 */
    fun volumeToIndex(volume: Int, max: Int): Int {
        if (volume <= 0) return 0
        return Math.round(max * volume.coerceIn(0, 100) / 100f).coerceIn(1, max)
    }
}
