package ro.massive.alarma

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// challenge: 0 none, 1 math, 2 shake. days: bit (DAY_OF_WEEK-1), 0 = one-time.
data class Alarm(
    var id: Int, var hour: Int = 7, var minute: Int = 0, var days: Int = 0, var enabled: Boolean = true,
    var label: String = "", var challenge: Int = 1, var dawn: Int = 10, var snooze: Int = 8,
    var maxSnooze: Int = 3, var sound: String = "", var wakeCheck: Boolean = true,
)

const val NO_SNOOZE = 99 // snooze count used for the "are you awake?" re-ring
const val TEST_ID = -2 // "Testează acum": never stored
fun testAlarm() = Alarm(TEST_ID, challenge = 0, dawn = 0, maxSnooze = 0, wakeCheck = false, label = "Test")

/** Saves the last crash so it shows on the main screen (no logcat on the user's phone). */
class CrashLog(private val c: Context, private val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(t: Thread, e: Throwable) {
        c.getSharedPreferences("alarms", 0).edit().putString("crash", java.util.Date().toString() + "\n" + e.stackTraceToString().take(3000)).commit()
        prev?.uncaughtException(t, e)
    }
    companion object {
        fun install(c: Context) {
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            if (prev !is CrashLog) Thread.setDefaultUncaughtExceptionHandler(CrashLog(c.applicationContext, prev))
        }
    }
}

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("alarms", 0)

    fun all(c: Context): MutableList<Alarm> {
        val arr = JSONArray(prefs(c).getString("list", "[]"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
            Alarm(o.getInt("id"), o.getInt("hour"), o.getInt("minute"), o.getInt("days"), o.getBoolean("enabled"),
                o.optString("label"), o.optInt("challenge", 1), o.optInt("dawn", 10), o.optInt("snooze", 8),
                o.optInt("maxSnooze", 3), o.optString("sound"), o.optBoolean("wakeCheck", true))
        }.toMutableList()
    }

    private fun save(c: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().put("id", a.id).put("hour", a.hour).put("minute", a.minute).put("days", a.days)
                .put("enabled", a.enabled).put("label", a.label).put("challenge", a.challenge).put("dawn", a.dawn)
                .put("snooze", a.snooze).put("maxSnooze", a.maxSnooze).put("sound", a.sound).put("wakeCheck", a.wakeCheck))
        }
        prefs(c).edit().putString("list", arr.toString()).apply()
    }

    fun get(c: Context, id: Int) = all(c).find { it.id == id }
    fun put(c: Context, a: Alarm) = save(c, all(c).filter { it.id != a.id }.plus(a).sortedBy { it.hour * 60 + it.minute })
    fun remove(c: Context, id: Int) = save(c, all(c).filter { it.id != id })
}

object Sched {
    fun am(c: Context): AlarmManager = c.getSystemService(AlarmManager::class.java)

    /** Next ring time (ms) still in the future; if its dawn already started, the dawn is just shorter. */
    fun nextRing(a: Alarm, now: Long = System.currentTimeMillis()): Long? {
        val cal = Calendar.getInstance()
        for (d in 0..7) {
            cal.timeInMillis = now
            cal.add(Calendar.DAY_OF_YEAR, d)
            cal.set(Calendar.HOUR_OF_DAY, a.hour); cal.set(Calendar.MINUTE, a.minute)
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis <= now) continue
            if (a.days == 0 || a.days and (1 shl (cal.get(Calendar.DAY_OF_WEEK) - 1)) != 0) return cal.timeInMillis
        }
        return null
    }

    fun ringIntent(c: Context) = Intent(c, RingService::class.java).setAction("ring")
    fun servicePi(c: Context, rc: Int, i: Intent): PendingIntent =
        PendingIntent.getForegroundService(c, rc, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun checkPi(c: Context, id: Int, action: String, rc: Int): PendingIntent =
        PendingIntent.getBroadcast(c, rc, Intent(c, CheckReceiver::class.java).setAction(action).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun setAt(c: Context, at: Long, pi: PendingIntent) {
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        am(c).setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
    }

    private fun ringAt(c: Context, rc: Int, id: Int, ringAt: Long, snoozes: Int, startAt: Long) =
        setAt(c, startAt, servicePi(c, rc, ringIntent(c).putExtra("id", id).putExtra("ringAt", ringAt).putExtra("snoozes", snoozes)))

    // request codes: id*10 + 0 regular, 1 snooze, 2 re-ring after wake check, 3 check, 4 "I'm awake"
    fun schedule(c: Context, a: Alarm) {
        cancel(c, a.id)
        if (!a.enabled) return
        val r = nextRing(a) ?: return
        ringAt(c, a.id * 10, a.id, r, 0, maxOf(r - a.dawn * 60_000L, System.currentTimeMillis()))
    }

    fun test(c: Context) {
        val t = System.currentTimeMillis() + 10_000L
        ringAt(c, -20, TEST_ID, t, 0, t)
    }

    fun cancel(c: Context, id: Int) {
        for (k in 0..2) am(c).cancel(servicePi(c, id * 10 + k, ringIntent(c)))
        am(c).cancel(checkPi(c, id, "check", id * 10 + 3))
    }

    fun snooze(c: Context, id: Int, minutes: Int, snoozes: Int) {
        val t = System.currentTimeMillis() + minutes * 60_000L
        ringAt(c, id * 10 + 1, id, t, snoozes, t)
    }

    fun wakeCheck(c: Context, id: Int) {
        val now = System.currentTimeMillis()
        setAt(c, now + 5 * 60_000L, checkPi(c, id, "check", id * 10 + 3))
        ringAt(c, id * 10 + 2, id, now + 7 * 60_000L, NO_SNOOZE, now + 7 * 60_000L)
    }

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("ring", "Alarmă", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel("check", "Ești treaz?", NotificationManager.IMPORTANCE_HIGH))
    }

    fun hm(h: Int, m: Int) = "%02d:%02d".format(h, m)
}

/** "Zori la fermă" palette. */
object Ui {
    const val EARTH = 0xFF1E1A14.toInt()   // background
    const val SOIL = 0xFF2E2820.toInt()    // rows, secondary buttons
    const val WHEAT = 0xFFE8C468.toInt()   // clock digits
    const val SUNRISE = 0xFFF08A4B.toInt() // primary action
    const val STRAW = 0xFFF5EBD6.toInt()   // body text
    val DIGITS: android.graphics.Typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)

    fun style(b: android.widget.Button, primary: Boolean) {
        b.background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 28f; setColor(if (primary) SUNRISE else SOIL) }
        b.setTextColor(if (primary) EARTH else STRAW)
        b.isAllCaps = false
        b.setPadding(32, 36, 32, 36)
    }
}
