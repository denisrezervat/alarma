package ro.massive.alarma

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SchedTest {
    private fun at(offsetMin: Int, now: Long) = Calendar.getInstance().apply { timeInMillis = now + offsetMin * 60_000L }

    @Test fun alarmSoonerThanDawnRingsToday() { // 10:38 -> 10:40 with 10 min dawn must not move to tomorrow
        val now = System.currentTimeMillis()
        val c = at(2, now)
        val r = Sched.nextRing(Alarm(1, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), dawn = 10), now)!!
        assertTrue(r > now && r - now <= 2 * 60_000L)
    }

    @Test fun pastTimeMovesToTomorrow() {
        val now = System.currentTimeMillis()
        val c = at(-1, now)
        val r = Sched.nextRing(Alarm(1, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), dawn = 0), now)!!
        assertTrue(r - now > 23 * 3_600_000L)
    }

    @Test fun weekdayMaskIsRespected() {
        val now = System.currentTimeMillis()
        val tomorrow = at(24 * 60, now).get(Calendar.DAY_OF_WEEK)
        val r = Sched.nextRing(Alarm(1, 6, 0, days = 1 shl (tomorrow - 1), dawn = 0), now)!!
        assertEquals(tomorrow, Calendar.getInstance().apply { timeInMillis = r }.get(Calendar.DAY_OF_WEEK))
    }
}
