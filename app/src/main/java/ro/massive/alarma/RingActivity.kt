package ro.massive.alarma

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

class RingActivity : Activity(), SensorEventListener {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private val texts = mutableListOf<TextView>()
    private var info: TextView? = null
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
        alarm = if (RingService.id == TEST_ID) testAlarm() else Store.get(this, RingService.id)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(48, 48, 48, 48) }
        setContentView(root)
        showMain()
        h.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!RingService.running) { finish(); return }
            // dawn: screen goes from dark red to warm white until ring time
            val total = (alarm?.dawn ?: 0) * 60_000L
            val left = RingService.ringAt - System.currentTimeMillis()
            val f = if (total <= 0 || left <= 0) 1f else (1f - left.toFloat() / total).coerceIn(0f, 1f)
            // dawn: deep red, through sunrise orange, to warm morning light
            root.setBackgroundColor(if (f < 0.5f) blend(0xFF2A0804.toInt(), Ui.SUNRISE, f * 2) else blend(Ui.SUNRISE, 0xFFFFF1D6.toInt(), f * 2 - 1))
            val fg = if (f < 0.35f) Ui.STRAW else Ui.EARTH
            texts.forEach { it.setTextColor(fg) }
            window.attributes = window.attributes.apply { screenBrightness = 0.02f + 0.98f * f }
            info?.text = if (left > 0) "Răsărit… alarma sună în ${left / 60_000 + 1} min" else ""
            h.postDelayed(this, 1000)
        }
    }

    private fun blend(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())

    private fun text(s: String, size: Float) = TextView(this).apply {
        text = s; textSize = size; gravity = Gravity.CENTER; typeface = Ui.DIGITS; texts.add(this); root.addView(this)
    }

    private fun button(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s; textSize = 22f; Ui.style(this, s == "Oprește" || s == "Verifică"); setOnClickListener { onClick() }
        root.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 32 })
    }

    private fun clear() { root.removeAllViews(); texts.clear(); info = null; shakeText = null }

    private fun showMain() {
        clear()
        val cal = Calendar.getInstance().apply { timeInMillis = RingService.ringAt }
        text(Sched.hm(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)), 72f)
        alarm?.label?.takeIf { it.isNotEmpty() }?.let { text(it, 24f) }
        info = text("", 18f)
        val a = alarm
        if (a != null && RingService.snoozes < a.maxSnooze) {
            val min = max(1, a.snooze shr RingService.snoozes)
            button("Amână $min min (${a.maxSnooze - RingService.snoozes} rămase)") {
                startService(Intent(this, RingService::class.java).setAction("snooze")); finish()
            }
        }
        button("Oprește") {
            when (a?.challenge ?: 0) { 1 -> math(0); 2 -> shake(); else -> dismiss() }
        }
    }

    private fun math(done: Int) {
        if (done >= 3) { dismiss(); return }
        clear()
        val x = Random.nextInt(11, 20); val y = Random.nextInt(3, 10); val z = Random.nextInt(10, 100)
        text("Exercițiul ${done + 1} din 3", 18f)
        text("$x × $y + $z = ?", 40f)
        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; textSize = 32f; gravity = Gravity.CENTER; setTextColor(Ui.EARTH); setBackgroundColor(Ui.STRAW) }
        root.addView(input, LinearLayout.LayoutParams(-1, -2))
        input.requestFocus()
        button("Verifică") { math(if (input.text.toString().toIntOrNull() == x * y + z) done + 1 else done) }
        button("Înapoi") { showMain() }
    }

    private fun shake() {
        clear()
        shakes = 0
        text("Scutură telefonul", 32f)
        shakeText = text("0 / 30", 48f)
        button("Înapoi") { sensors?.unregisterListener(this); showMain() }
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
