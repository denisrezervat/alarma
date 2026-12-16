package ro.massive.alarma

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {
    private lateinit var list: LinearLayout
    private var editing: Alarm? = null
    private var soundBtn: Button? = null

    // Monday-first, as Calendar.DAY_OF_WEEK values
    private val dayNames = listOf("L", "Ma", "Mi", "J", "V", "S", "D")
    private val dayValues = listOf(2, 3, 4, 5, 6, 7, 1)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        CrashLog.install(this)
        Sched.channels(this)
        Updater.check(this, silent = true)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 72, 40, 40) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.EARTH); addView(list) })
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        list.removeAllViews()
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

        list.addView(TextView(this).apply { text = "Alarme"; textSize = 34f; typeface = Ui.DIGITS; setTextColor(Ui.STRAW); setPadding(8, 0, 0, 32) })
        list.addView(Button(this).apply {
            text = "Alarmă nouă"; textSize = 20f; Ui.style(this, true)
            setOnClickListener { edit(Alarm(id = (Store.all(this@MainActivity).maxOfOrNull { it.id } ?: 0) + 1)) }
        })
        getSharedPreferences("alarms", 0).getString("crash", null)?.let { crash ->
            list.addView(TextView(this).apply {
                text = "Ultima eroare (fă o captură de ecran și trimite-o lui Claude; atinge ca să o ștergi):\n$crash"
                textSize = 11f; setTextColor(Ui.SUNRISE); setPadding(8, 0, 8, 24)
                setOnClickListener { getSharedPreferences("alarms", 0).edit().remove("crash").apply(); refresh() }
            })
        }
        val all = Store.all(this)
        if (all.isEmpty()) list.addView(TextView(this).apply {
            text = "Nicio alarmă încă. Apasă „Alarmă nouă” ca să setezi prima."; setTextColor(Ui.STRAW); textSize = 17f; setPadding(8, 48, 8, 0)
        })
        all.forEach { a -> list.addView(row(a), LinearLayout.LayoutParams(-1, -2).apply { topMargin = 24 }) }
        listOf("Testează acum (sună în 10 secunde)" to { Sched.test(this); Toast.makeText(this, "Sună în 10 secunde. Poți bloca telefonul.", Toast.LENGTH_LONG).show() },
            "Caută actualizare" to { Updater.check(this, silent = false) }).forEach { (t, f) ->
            list.addView(Button(this).apply { text = t; Ui.style(this, false); setOnClickListener { f() } },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = 40 })
        }
    }

    private fun warn(msg: String, i: Intent) = list.addView(Button(this).apply {
        text = msg; Ui.style(this, false); setTextColor(Ui.SUNRISE); setOnClickListener { runCatching { startActivity(i) } }
    }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 24 })

    private fun daysText(days: Int) =
        if (days == 0) "o singură dată"
        else if (days == 127) "zilnic"
        else dayValues.indices.filter { days and (1 shl (dayValues[it] - 1)) != 0 }.joinToString(" ") { dayNames[it] }

    private fun row(a: Alarm) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(40, 28, 32, 28)
        background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 28f; setColor(Ui.SOIL) }
        alpha = if (a.enabled) 1f else 0.55f
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { text = Sched.hm(a.hour, a.minute); textSize = 44f; typeface = Ui.DIGITS; setTextColor(Ui.WHEAT) })
            addView(TextView(context).apply {
                text = daysText(a.days) + (if (a.label.isNotEmpty()) ", " + a.label else ""); textSize = 16f; setTextColor(Ui.STRAW)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(Switch(context).apply {
            isChecked = a.enabled
            setOnCheckedChangeListener { _, on -> a.enabled = on; Store.put(context, a); Sched.schedule(context, a); if (on) toastNext(a); refresh() }
        })
        setOnClickListener { edit(a) }
        setOnLongClickListener {
            AlertDialog.Builder(context).setMessage("Ștergi alarma de la ${Sched.hm(a.hour, a.minute)}?")
                .setPositiveButton("Șterge") { _, _ -> Sched.cancel(context, a.id); Store.remove(context, a.id); refresh() }
                .setNegativeButton("Nu", null).show()
            true
        }
    }

    private fun toastNext(a: Alarm) {
        val r = Sched.nextRing(a) ?: return
        val mins = (r - System.currentTimeMillis()) / 60_000
        Toast.makeText(this, "Sună peste ${mins / 60} h ${mins % 60} min", Toast.LENGTH_LONG).show()
    }

    private fun radios(parent: LinearLayout, title: String, labels: List<String>, selected: Int): RadioGroup {
        parent.addView(TextView(this).apply { text = title; setPadding(0, 24, 0, 0) })
        val g = RadioGroup(this)
        labels.forEachIndexed { i, s -> g.addView(RadioButton(this).apply { id = 1000 + i; text = s }) }
        g.check(1000 + selected)
        parent.addView(g)
        return g
    }

    private fun number(parent: LinearLayout, title: String, value: Int) = EditText(this).apply {
        parent.addView(TextView(this@MainActivity).apply { text = title; setPadding(0, 24, 0, 0) })
        inputType = InputType.TYPE_CLASS_NUMBER; setText(value.toString())
        parent.addView(this)
    }

    private fun edit(orig: Alarm) {
        val a = orig.copy()
        editing = a
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 16, 40, 16) }
        val tp = TimePicker(this).apply { setIs24HourView(true); hour = a.hour; minute = a.minute }
        box.addView(tp)

        box.addView(TextView(this).apply { text = "Zile (nimic bifat = o singură dată)" })
        val dayRow = LinearLayout(this)
        val checks = dayValues.mapIndexed { i, d ->
            CheckBox(this).apply { text = dayNames[i]; isChecked = a.days and (1 shl (d - 1)) != 0; dayRow.addView(this) }
        }
        box.addView(HorizontalScrollView(this).apply { addView(dayRow) })

        val label = EditText(this).apply { hint = "Etichetă (ex: Fermă)"; setText(a.label) }
        box.addView(label)

        val challenge = radios(box, "Cum o oprești", listOf("Simplu, cu un buton", "Calcul: 3 exerciții", "Scuturi telefonul de 30 de ori"), a.challenge)
        val dawnOptions = listOf(0, 10, 20, 30)
        val dawn = radios(box, "Lumină de răsărit pe ecran înainte de sunet",
            listOf("Fără", "10 min", "20 min", "30 min"), dawnOptions.indexOf(a.dawn).coerceAtLeast(0))
        val snooze = number(box, "Prima amânare (minute; fiecare următoare e la jumătate)", a.snooze)
        val maxSnooze = number(box, "Număr maxim de amânări", a.maxSnooze)
        val wake = CheckBox(this).apply { text = "Verificare „Ești treaz?” la 5 min după oprire"; isChecked = a.wakeCheck }
        box.addView(wake)
        soundBtn = Button(this).apply {
            text = soundName(a.sound)
            setOnClickListener {
                startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, a.sound.takeIf { it.isNotEmpty() }?.let(Uri::parse)), 1)
            }
        }
        box.addView(soundBtn)
        box.addView(Button(this).apply {
            text = "Sau alege un MP3 de pe telefon"
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 2)
            }
        })

        AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Salvează") { _, _ ->
                a.hour = tp.hour; a.minute = tp.minute
                a.days = dayValues.indices.filter { checks[it].isChecked }.sumOf { 1 shl (dayValues[it] - 1) }
                a.label = label.text.toString().trim()
                a.challenge = challenge.checkedRadioButtonId - 1000
                a.dawn = dawnOptions[dawn.checkedRadioButtonId - 1000]
                a.snooze = (snooze.text.toString().toIntOrNull() ?: 8).coerceIn(1, 60)
                a.maxSnooze = (maxSnooze.text.toString().toIntOrNull() ?: 3).coerceIn(0, 10)
                a.wakeCheck = wake.isChecked
                a.enabled = true
                Store.put(this, a); Sched.schedule(this, a); toastNext(a); refresh()
            }
            .setNegativeButton("Anulează", null).show()
    }

    private fun soundName(s: String) =
        "Sunet: " + if (s.isEmpty()) "implicit" else (runCatching { RingtoneManager.getRingtone(this, Uri.parse(s))?.getTitle(this) }.getOrNull() ?: "ales")

    @Deprecated("plain Activity API")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res != RESULT_OK) return
        @Suppress("DEPRECATION")
        val uri = when (req) {
            1 -> data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            // keep read access to the file after reboot, or the alarm falls back to the default sound
            2 -> data?.data?.also { runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            else -> return
        }
        editing?.sound = uri?.toString() ?: ""
        soundBtn?.text = soundName(editing?.sound ?: "")
    }
}
