package ro.massive.alarma

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

class RingActivity : Activity(), SensorEventListener {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var dawn: DawnView
    private lateinit var content: LinearLayout
    private var status: TextView? = null
    private var alarm: Alarm? = null
    private var sensors: SensorManager? = null
    private var shakes = 0
    private var lastShake = 0L
    private var shakeText: TextView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!RingService.running) { finish(); return }
        Ui.init(this)
        alarm = if (RingService.id == TEST_ID) testAlarm() else Store.get(this, RingService.id)
        dawn = DawnView(this)
        content = Ui.column(this).apply { setPadding(Ui.dpi(context, 20), Ui.dpi(context, 72), Ui.dpi(context, 20), Ui.dpi(context, 40)) }
        setContentView(FrameLayout(this).apply { addView(dawn); addView(content) })
        showMain()
        h.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!RingService.running) { finish(); return }
            val total = (alarm?.dawn ?: 0) * 60_000L
            val left = RingService.ringAt - System.currentTimeMillis()
            val f = if (total <= 0 || left <= 0) 1f else (1f - left.toFloat() / total).coerceIn(0f, 1f)
            dawn.progress = f
            window.attributes = window.attributes.apply { screenBrightness = 0.02f + 0.98f * f }
            status?.text = if (left > 0) "Răsărit. Sună în ${left / 60_000 + 1} min" else "Bună dimineața"
            h.postDelayed(this, 1000)
        }
    }

    private fun spacer() = LinearLayout(this).also { content.addView(it, LinearLayout.LayoutParams(-1, 0, 1f)) }

    private fun showMain() {
        content.removeAllViews(); shakeText = null
        val c: Context = this
        val cal = Calendar.getInstance().apply { timeInMillis = RingService.ringAt }
        val panel = Ui.column(c).apply {
            background = Ui.glass(c, 44f); gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dpi(c, 28), Ui.dpi(c, 18), Ui.dpi(c, 28), Ui.dpi(c, 22))
            alarm?.label?.takeIf { it.isNotEmpty() }?.let { addView(Ui.text(c, it, 17f)) }
            addView(Ui.text(c, Sched.hm(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)), 120f, Ui.TEXT, Ui.cond).apply { includeFontPadding = false })
            status = Ui.text(c, "", 17f).also { addView(it) }
        }
        content.addView(panel, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        spacer()
        val a = alarm
        if (a != null && RingService.snoozes < a.maxSnooze) {
            val min = max(1, a.snooze shr RingService.snoozes)
            content.addView(Ui.button(c, "Amână $min min (mai poți de ${a.maxSnooze - RingService.snoozes} ori)", 0) {
                startService(Intent(c, RingService::class.java).setAction("snooze")); finish()
            }.apply { minHeight = Ui.dpi(c, 64); textSize = 19f }, Ui.full())
        }
        content.addView(Ui.button(c, "Oprește", 2) {
            when (a?.challenge ?: 0) { 1 -> math(0); 2 -> shake(); else -> dismiss() }
        }.apply { minHeight = Ui.dpi(c, 72); textSize = 22f }, Ui.full().apply { topMargin = Ui.dpi(c, 12) })
    }

    /** Mission screen: progress segments, the problem, and a big keypad for sleepy fingers. */
    private fun math(done: Int) {
        if (done >= 3) { dismiss(); return }
        content.removeAllViews(); status = null
        val c: Context = this
        val x = Random.nextInt(11, 20); val y = Random.nextInt(3, 10); val z = Random.nextInt(10, 100)
        var typed = ""
        content.addView(Ui.text(c, "Misiunea ${done + 1} din 3", 16f, Ui.TEXT, Ui.bold))
        content.addView(Ui.row(c, 6).apply {
            for (i in 0 until 3) addView(LinearLayout(c).apply {
                background = if (i < done) Ui.lens(c, 4f, 0xFF7CF2B0.toInt(), 0xFF5ED99A.toInt()) else if (i == done) Ui.sun(c, 4f) else Ui.glass(c, 4f)
            }, LinearLayout.LayoutParams(0, Ui.dpi(c, 8), 1f))
        }, Ui.full().apply { topMargin = Ui.dpi(c, 8) })
        val answer = Ui.text(c, "?", 48f, Ui.WHEAT, Ui.cond).apply { gravity = Gravity.CENTER }
        content.addView(Ui.column(c, 8).apply {
            background = Ui.glass(c, 32f); gravity = Gravity.CENTER; setPadding(0, Ui.dpi(c, 28), 0, Ui.dpi(c, 28))
            addView(Ui.text(c, "$x × $y + $z", 56f, Ui.TEXT, Ui.cond).apply { gravity = Gravity.CENTER }, Ui.full())
            addView(answer, Ui.full())
        }, Ui.full().apply { topMargin = Ui.dpi(c, 18) })
        spacer()
        val grid = GridLayout(c).apply { columnCount = 3 }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "Gata")
        keys.forEach { k ->
            val style = if (k == "Gata") 1 else 0
            grid.addView(Ui.button(c, k, style) {
                when (k) {
                    "⌫" -> typed = typed.dropLast(1)
                    "Gata" -> { math(if (typed.toIntOrNull() == x * y + z) done + 1 else done); return@button }
                    else -> if (typed.length < 4) typed += k
                }
                answer.text = typed.ifEmpty { "?" }
            }.apply {
                textSize = if (k == "Gata") 18f else 26f
                if (k == "⌫") contentDescription = "Șterge o cifră"
            }, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply {
                width = 0; height = Ui.dpi(c, 64); setMargins(Ui.dpi(c, 5), Ui.dpi(c, 5), Ui.dpi(c, 5), Ui.dpi(c, 5))
            })
        }
        content.addView(grid, Ui.full())
        content.addView(Ui.button(c, "Înapoi", 3) { showMain() }.apply { setTextColor(Ui.TEXT) }, Ui.wrap().apply { gravity = Gravity.CENTER_HORIZONTAL })
    }

    private fun shake() {
        content.removeAllViews(); status = null; shakes = 0
        val c: Context = this
        content.addView(Ui.column(c, 8).apply {
            background = Ui.glass(c, 32f); gravity = Gravity.CENTER; setPadding(0, Ui.dpi(c, 32), 0, Ui.dpi(c, 32))
            addView(Ui.text(c, "Scutură telefonul", 28f, Ui.TEXT, Ui.bold).apply { gravity = Gravity.CENTER }, Ui.full())
            shakeText = Ui.text(c, "0 / 30", 64f, Ui.WHEAT, Ui.cond).apply { gravity = Gravity.CENTER }
            addView(shakeText, Ui.full())
        }, Ui.full())
        spacer()
        content.addView(Ui.button(c, "Înapoi", 0) { sensors?.unregisterListener(this); showMain() }, Ui.full())
        sensors = getSystemService(SensorManager::class.java)
        val acc = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (acc == null) { dismiss(); return } // no accelerometer: don't trap the user
        sensors?.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        val now = System.currentTimeMillis()
        if (g > 22f && now - lastShake > 250) {
            lastShake = now; shakes++
            shakeText?.text = "$shakes / 30"
            if (shakes >= 30) dismiss()
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun dismiss() {
        sensors?.unregisterListener(this)
        startService(Intent(this, RingService::class.java).setAction("dismiss"))
        finish()
    }

    @Deprecated("back is disabled while ringing")
    override fun onBackPressed() {}

    override fun onDestroy() { h.removeCallbacksAndMessages(null); sensors?.unregisterListener(this); super.onDestroy() }
}
