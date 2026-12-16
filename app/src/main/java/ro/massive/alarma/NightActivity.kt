package ro.massive.alarma

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

/** Bedside clock while sleep is tracked: dim red light, which disturbs sleep the least. */
class NightActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private val red = 0xFFC9645A.toInt()
    private val dim = 0xFFA65049.toInt()
    private lateinit var ring: RingView
    private lateinit var clock: TextView
    private lateinit var alarmText: TextView
    private lateinit var leftText: TextView
    private lateinit var slept: TextView
    private val opened = System.currentTimeMillis()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        val c: Context = this
        ring = RingView(c)
        clock = Ui.text(c, "", 80f, red, Ui.cond).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        alarmText = Ui.text(c, "", 16f, dim).apply { gravity = Gravity.CENTER }
        leftText = Ui.text(c, "", 30f, red, Ui.cond).apply { gravity = Gravity.CENTER }
        slept = Ui.text(c, "", 30f, red, Ui.cond).apply { gravity = Gravity.CENTER }
        val dial = FrameLayout(c).apply {
            addView(ring)
            addView(Ui.column(c).apply { gravity = Gravity.CENTER; addView(clock, Ui.full()); addView(alarmText, Ui.full()) },
                FrameLayout.LayoutParams(-1, -1))
        }
        val stats = Ui.row(c, 36).apply {
            gravity = Gravity.CENTER
            addView(Ui.column(c).apply { addView(leftText, Ui.full()); addView(Ui.text(c, "până la alarmă", 14f, dim).apply { gravity = Gravity.CENTER }, Ui.full()) })
            addView(Ui.column(c).apply { addView(slept, Ui.full()); addView(Ui.text(c, "de când ai pornit", 14f, dim).apply { gravity = Gravity.CENTER }, Ui.full()) })
        }
        val stop = Ui.button(c, "Opresc urmărirea", 3) {
            startService(Intent(c, SleepService::class.java).setAction("stop")); finish()
        }.apply { setTextColor(dim) }
        setContentView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(Color.BLACK)
            addView(dial, LinearLayout.LayoutParams(Ui.dpi(c, 300), Ui.dpi(c, 300)))
            addView(stats, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(c, 28) })
            addView(Ui.text(c, "Lasă telefonul pe saltea, la încărcat. Poți bloca ecranul.", 14f, dim).apply {
                gravity = Gravity.CENTER; setPadding(Ui.dpi(c, 32), Ui.dpi(c, 36), Ui.dpi(c, 32), 0)
            }, Ui.full())
            addView(stop, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(c, 12) })
        })
        h.post(tick)
    }

    private fun hm(ms: Long) = "${ms / 3_600_000} h %02d".format(ms / 60_000 % 60)

    private val tick = object : Runnable {
        override fun run() {
            // grace period: the service may still be starting when this screen opens
            if (!SleepService.running && System.currentTimeMillis() - opened > 3_000) { finish(); return }
            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance()
            clock.text = Sched.hm(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            slept.text = hm(now - SleepService.start)
            val next = SleepStore.nextAlarm(this@NightActivity)
            if (next == null) {
                alarmText.text = "Nicio alarmă pornită"; leftText.text = "–"; ring.progress = 0f
            } else {
                val a = Calendar.getInstance().apply { timeInMillis = next.second }
                val e = Calendar.getInstance().apply { timeInMillis = next.second - SleepLogic.WINDOW_MIN * 60_000L }
                alarmText.text = "Te trezește între ${Sched.hm(e.get(Calendar.HOUR_OF_DAY), e.get(Calendar.MINUTE))} și ${Sched.hm(a.get(Calendar.HOUR_OF_DAY), a.get(Calendar.MINUTE))}"
                leftText.text = hm(next.second - now)
                ring.progress = (now - SleepService.start).toFloat() / (next.second - SleepService.start)
            }
            h.postDelayed(this, if (SleepService.running) 30_000L else 1_000L)
        }
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
