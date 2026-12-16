package ro.massive.alarma

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        CrashLog.install(this)
        Ui.init(this)
        Sched.channels(this)
        Updater.check(this, silent = true)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        list = Ui.column(this, 12).apply { setPadding(Ui.dpi(context, 20), Ui.dpi(context, 56), Ui.dpi(context, 20), Ui.dpi(context, 130)) }
        val root = FrameLayout(this).apply { background = Ui.background(context) }
        root.addView(ScrollView(this).apply { addView(list); isVerticalScrollBarEnabled = false })
        // floating capsule: test + new alarm
        val bar = Ui.row(this, 6).apply { background = Ui.glass(context); setPadding(Ui.dpi(context, 6), Ui.dpi(context, 6), Ui.dpi(context, 6), Ui.dpi(context, 6)) }
        bar.addView(Ui.button(this, "Testează acum", 3) {
            Sched.test(this); Toast.makeText(this, "Sună în 10 secunde. Poți bloca telefonul.", Toast.LENGTH_LONG).show()
        }.apply { setTextColor(Ui.TEXT) })
        bar.addView(Ui.button(this, "+", 1) { startActivity(Intent(this, EditActivity::class.java)) }.apply {
            textSize = 26f; contentDescription = "Alarmă nouă"; minWidth = Ui.dpi(context, 52); setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(Ui.dpi(context, 52), Ui.dpi(context, 52))
        })
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dpi(this@MainActivity, 36) })
        setContentView(root)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        list.removeAllViews()
        val c: Context = this
        list.addView(Ui.text(c, SimpleDateFormat("EEEE, d MMMM", Locale("ro")).format(System.currentTimeMillis()).replaceFirstChar { it.uppercase() }, 17f, Ui.MUTED))
        warnings()
        getSharedPreferences("alarms", 0).getString("crash", null)?.let { crash ->
            list.addView(Ui.text(c, "Ultima eroare (fă o captură de ecran și trimite-o lui Claude; atinge ca să o ștergi):\n$crash", 11f, Ui.SUN).apply {
                setOnClickListener { getSharedPreferences("alarms", 0).edit().remove("crash").apply(); refresh() }
            })
        }
        hero()
        lastNight()
        val all = Store.all(c)
        if (all.isEmpty()) list.addView(Ui.text(c, "Nicio alarmă încă. Apasă + ca să setezi prima.", 17f, Ui.MUTED).apply { setPadding(8, 24, 8, 0) })
        all.forEach { list.addView(pill(it), Ui.full()) }
        list.addView(Ui.button(c, "Caută actualizare", 3) { Updater.check(this, silent = false) }, Ui.wrap())
    }

    private fun warnings() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent())
            warn("Permite afișarea pe tot ecranul, ca alarma să apară peste ecranul blocat",
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        if (Build.VERSION.SDK_INT in 31..32 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
            warn("Permite alarmele exacte", Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        // Samsung puts unused apps to sleep; an exemption keeps alarms reliable
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
            warn("Scoate aplicația de la economisirea bateriei, ca alarmele să nu fie oprite",
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }

    private fun warn(msg: String, i: Intent) = list.addView(Ui.button(this, msg, 0) { runCatching { startActivity(i) } }.apply {
        setTextColor(Ui.SUN_LIGHT); textSize = 15f; background = Ui.glass(context, 24f); setPadding(Ui.dpi(context, 18), Ui.dpi(context, 12), Ui.dpi(context, 18), Ui.dpi(context, 12))
    }, Ui.full())

    private fun hero() {
        val c: Context = this
        val card = Ui.column(c).apply { background = Ui.glass(c, 36f); setPadding(Ui.dpi(c, 24), Ui.dpi(c, 20), Ui.dpi(c, 24), Ui.dpi(c, 22)) }
        val next = SleepStore.nextAlarm(c)
        if (next == null) {
            card.addView(Ui.text(c, "Nicio alarmă pornită", 17f, Ui.MUTED))
        } else {
            val cal = Calendar.getInstance().apply { timeInMillis = next.second }
            val mins = (next.second - System.currentTimeMillis()) / 60_000
            val bed = Calendar.getInstance().apply { timeInMillis = SleepLogic.bedtime(next.second) }
            card.addView(Ui.text(c, "Următoarea alarmă", 15f, Ui.MUTED))
            card.addView(Ui.text(c, Sched.hm(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)), 96f, Ui.WHEAT, Ui.cond).apply { includeFontPadding = false })
            card.addView(Ui.text(c, "Peste ${mins / 60} h ${mins % 60} min", 17f))
            card.addView(Ui.text(c, "Culcă-te la ${Sched.hm(bed.get(Calendar.HOUR_OF_DAY), bed.get(Calendar.MINUTE))} ca să dormi 8 ore", 15f, Ui.MUTED))
        }
        list.addView(card, Ui.full())
        if (SleepService.running)
            list.addView(Ui.button(c, "Îți urmăresc somnul. Deschide ceasul de noptieră", 0) { startActivity(Intent(c, NightActivity::class.java)) }, Ui.full())
        else
            list.addView(Ui.button(c, "Pornește noaptea", 1) { startNight() }, Ui.full())
    }

    private fun startNight() {
        AlertDialog.Builder(this).setTitle("Urmărirea somnului")
            .setMessage("Pune telefonul pe saltea, lângă pernă, și lasă-l la încărcat. Dacă ai o alarmă în următoarele ore, te poate trezi cu până la ${SleepLogic.WINDOW_MIN} minute mai devreme, când dormi ușor.")
            .setPositiveButton("Pornește") { _, _ ->
                startForegroundService(Intent(this, SleepService::class.java))
                startActivity(Intent(this, NightActivity::class.java))
            }
            .setNegativeButton("Anulează", null).show()
    }

    private fun lastNight() {
        val nights = SleepStore.nights(this)
        val n = nights.lastOrNull() ?: return
        val c: Context = this
        val card = Ui.column(c, 6).apply { background = Ui.glass(c, 32f); setPadding(Ui.dpi(c, 22), Ui.dpi(c, 18), Ui.dpi(c, 22), Ui.dpi(c, 18)) }
        card.addView(Ui.text(c, "Ultima noapte", 15f, Ui.MUTED))
        card.addView(Ui.row(c, 16).apply {
            addView(Ui.text(c, "${n.asleepMin / 60} h ${n.asleepMin % 60} min", 34f, Ui.TEXT, Ui.cond))
            addView(Ui.text(c, "somn liniștit ${n.calmPct}%", 15f, Ui.MUTED))
        })
        card.addView(SparkView(c, n.moves), Ui.full())
        val week = nights.takeLast(7)
        if (week.size >= 2) {
            val days = listOf("D", "L", "Ma", "Mi", "J", "V", "S")
            card.addView(Ui.text(c, "Ultimele ${week.size} nopți (linia = 8 ore)", 15f, Ui.MUTED).apply { setPadding(0, Ui.dpi(c, 10), 0, 0) })
            card.addView(BarsView(c, week.map { it.asleepMin / 60f },
                week.map { days[Calendar.getInstance().apply { timeInMillis = it.end }.get(Calendar.DAY_OF_WEEK) - 1] }), Ui.full())
        }
        list.addView(card, Ui.full())
    }

    private fun daysText(days: Int) = when (days) {
        0 -> "o dată"
        127 -> "zilnic"
        31 shl 1 -> "L–V"
        else -> listOf(2, 3, 4, 5, 6, 7, 1).zip(listOf("L", "Ma", "Mi", "J", "V", "S", "D"))
            .filter { days and (1 shl (it.first - 1)) != 0 }.joinToString(" ") { it.second }
    }

    private fun pill(a: Alarm) = Ui.row(this, 12).apply {
        val c: Context = this@MainActivity
        background = Ui.glass(c); alpha = if (a.enabled) 1f else 0.75f
        setPadding(Ui.dpi(c, 24), Ui.dpi(c, 8), Ui.dpi(c, 14), Ui.dpi(c, 8))
        addView(Ui.text(c, Sched.hm(a.hour, a.minute), 36f, Ui.TEXT, Ui.cond))
        addView(Ui.text(c, daysText(a.days) + (if (a.label.isNotEmpty()) ", " + a.label else ""), 14f, Ui.MUTED).apply { maxLines = 2 }, Ui.weight())
        addView(Ui.switch(c, a.enabled, "Alarma de la ${Sched.hm(a.hour, a.minute)}") { on ->
            a.enabled = on; Store.put(c, a); Sched.schedule(c, a); refresh()
        })
        setOnClickListener { startActivity(Intent(c, EditActivity::class.java).putExtra("id", a.id)) }
    }
}
