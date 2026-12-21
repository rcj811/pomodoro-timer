package tw.rcj811.pomodoro

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerEngineTest {
    private val s = Settings(focusMin = 25, shortMin = 5, longMin = 15, rounds = 4)

    @Test fun durations() {
        assertEquals(25 * 60_000L, TimerEngine.durationMs(Phase.FOCUS, s))
        assertEquals(5 * 60_000L, TimerEngine.durationMs(Phase.SHORT_BREAK, s))
        assertEquals(15 * 60_000L, TimerEngine.durationMs(Phase.LONG_BREAK, s))
        assertEquals(60_000L, TimerEngine.durationMs(Phase.FOCUS, s.copy(focusMin = 0)))
    }

    @Test fun fullCycleGoesToLongBreakAfterFourFocus() {
        var st = TimerState(todayKey = "d")
        val seq = mutableListOf<Phase>()
        repeat(8) {
            st = TimerEngine.afterFinish(st.copy(status = Status.RUNNING), s, "d")
            seq += st.phase
        }
        assertEquals(
            listOf(Phase.SHORT_BREAK, Phase.FOCUS, Phase.SHORT_BREAK, Phase.FOCUS,
                Phase.SHORT_BREAK, Phase.FOCUS, Phase.LONG_BREAK, Phase.FOCUS), seq)
        assertEquals(0, st.completedInCycle)
        assertEquals(4, st.todayCount)
        assertEquals(Status.IDLE, st.status)
    }

    @Test fun todayCountResetsOnNewDay() {
        val st = TimerState(todayKey = "old", todayCount = 7)
        assertEquals(1, TimerEngine.afterFinish(st, s, "new").todayCount)
    }

    @Test fun skipDoesNotCount() {
        val st = TimerEngine.afterSkip(TimerState(completedInCycle = 2))
        assertEquals(Phase.SHORT_BREAK, st.phase)
        assertEquals(2, st.completedInCycle)
    }

    @Test fun remainingAndFormat() {
        val st = TimerState(status = Status.RUNNING, endAt = 100_000L)
        assertEquals(40_000L, TimerEngine.remaining(st, s, 60_000L))
        assertEquals(0L, TimerEngine.remaining(st, s, 200_000L))
        assertEquals("25:00", TimerEngine.format(25 * 60_000L))
        assertEquals("00:01", TimerEngine.format(1L))
        assertEquals("00:00", TimerEngine.format(0L))
    }

    @Test fun volumeMapping() {
        assertEquals(0, TimerEngine.volumeToIndex(0, 7))
        assertEquals(1, TimerEngine.volumeToIndex(1, 7))
        assertEquals(7, TimerEngine.volumeToIndex(100, 7))
        assertEquals(4, TimerEngine.volumeToIndex(50, 7))
    }
}
