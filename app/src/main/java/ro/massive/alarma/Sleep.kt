package ro.massive.alarma

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.sqrt

data class Night(val start: Long, val end: Long, val asleepMin: Int, val calmPct: Int, val moves: List<Int>)

/** Pure sleep math, unit-tested. moves = movement score per minute. */
object SleepLogic {
    // shortcut: thresholds guessed for a phone on a mattress; tune from the raw scores saved with each night
    const val MOVE = 4           // a minute with at least this score counts as restless
    const val JOLT = 0.25f       // m/s² change between samples that counts as one movement
    const val WINDOW_MIN = 15    // smart wake: may ring up to this many minutes early
    const val SLEEP_NEED_MIN = 8 * 60
    const val FALL_ASLEEP_MIN = 15

    /** Ring early when we are inside the window and the last minutes show light-sleep movement. */
    fun shouldWake(now: Long, ringAt: Long, moves: List<Int>): Boolean =
        ringAt - now in 1..WINDOW_MIN * 60_000L && moves.takeLast(2).any { it >= MOVE }

    /** Asleep from the first 10 calm minutes in a row; null if that never happened. */
    fun fellAsleepAt(moves: List<Int>): Int? = (0..moves.size - 10).firstOrNull { i -> (i until i + 10).all { moves[it] < MOVE } }

    fun summary(start: Long, end: Long, moves: List<Int>): Night {
        val from = fellAsleepAt(moves) ?: moves.size
        val asleep = moves.drop(from)
        val calm = if (asleep.isEmpty()) 0 else asleep.count { it < MOVE } * 100 / asleep.size
        return Night(start, end, asleep.size, calm, moves)
    }

    /** When to go to bed to sleep SLEEP_NEED_MIN before ringAt. */
    fun bedtime(ringAt: Long) = ringAt - (SLEEP_NEED_MIN + FALL_ASLEEP_MIN) * 60_000L
}

object SleepStore {
    private fun prefs(c: Context) = c.getSharedPreferences("sleep", 0)

    fun nights(c: Context): List<Night> {
        val arr = JSONArray(prefs(c).getString("nights", "[]"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
            val m = o.getJSONArray("moves")
            Night(o.getLong("start"), o.getLong("end"), o.getInt("asleep"), o.getInt("calm"), (0 until m.length()).map { m.getInt(it) })
        }
    }

    fun add(c: Context, n: Night) {
        val list = (nights(c) + n).takeLast(30)
        val arr = JSONArray()
        list.forEach { x -> arr.put(JSONObject().put("start", x.start).put("end", x.end).put("asleep", x.asleepMin).put("calm", x.calmPct).put("moves", JSONArray(x.moves))) }
        prefs(c).edit().putString("nights", arr.toString()).apply()
    }

    /** Earliest upcoming ring among enabled alarms: (id, ringAt). */
    fun nextAlarm(c: Context): Pair<Int, Long>? =
        Store.all(c).filter { it.enabled }.mapNotNull { a -> Sched.nextRing(a)?.let { a.id to it } }.minByOrNull { it.second }
}

/** Phone on the mattress: counts movements per minute from the accelerometer, wakes in light sleep. */
class SleepService : Service(), SensorEventListener {
    companion object {
        @Volatile var running = false
        var start = 0L
        val moves = mutableListOf<Int>()
    }

    private val h = Handler(Looper.getMainLooper())
    private var count = 0
    private var last = -1f
    private var lock: PowerManager.WakeLock? = null
    private var woke = false

    override fun onBind(i: Intent?) = null

    override fun onCreate() { super.onCreate(); CrashLog.install(this) }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == "stop") { finishNight(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY
        Sched.channels(this)
        val pi = PendingIntent.getActivity(this, 5, Intent(this, NightActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "sleep").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Îți urmăresc somnul").setContentText("Lasă telefonul pe saltea, la încărcat.")
            .setContentIntent(pi).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) else startForeground(3, n)
        running = true; start = System.currentTimeMillis(); moves.clear(); woke = false
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alarma:somn").apply { acquire(14 * 3_600_000L) }
        val sm = getSystemService(SensorManager::class.java)
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        h.postDelayed(minute, 60_000L)
        return START_NOT_STICKY
    }

    private val minute = object : Runnable {
        override fun run() {
            moves.add(count); count = 0
            val next = SleepStore.nextAlarm(this@SleepService)
            if (!woke && next != null && SleepLogic.shouldWake(System.currentTimeMillis(), next.second, moves)) {
                woke = true
                Sched.ringNow(this@SleepService, next.first)
            }
            if (moves.size >= 14 * 60) finishNight() else h.postDelayed(this, 60_000L)
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        if (last >= 0 && abs(g - last) > SleepLogic.JOLT) count++
        last = g
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun finishNight() {
        if (running && moves.size >= 30) SleepStore.add(this, SleepLogic.summary(start, System.currentTimeMillis(), moves.toList()))
        cleanup()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup() {
        h.removeCallbacksAndMessages(null)
        getSystemService(SensorManager::class.java).unregisterListener(this)
        lock?.takeIf { it.isHeld }?.release(); lock = null
        running = false
    }

    override fun onDestroy() { cleanup(); super.onDestroy() }
}
