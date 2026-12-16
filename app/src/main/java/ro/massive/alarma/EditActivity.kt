package ro.massive.alarma

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Full-page alarm editor (replaces the old dialog). */
class EditActivity : Activity() {
    private lateinit var a: Alarm
    private var isNew = true
    private lateinit var timeH: Button
    private lateinit var timeM: Button
    private lateinit var whenText: TextView
    private lateinit var soundText: TextView
    private val dayValues = listOf(2, 3, 4, 5, 6, 7, 1)
    private val dayNames = listOf("L", "Ma", "Mi", "J", "V", "S", "D")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ui.init(this)
        val id = intent.getIntExtra("id", -1)
        val found = Store.get(this, id)
        isNew = found == null
        a = found?.copy() ?: Alarm(id = (Store.all(this).maxOfOrNull { it.id } ?: 0) + 1)
        val c: Context = this

        val sheet = Ui.column(c, 16).apply {
            background = Ui.glass(c, 40f)
            setPadding(Ui.dpi(c, 18), Ui.dpi(c, 16), Ui.dpi(c, 18), Ui.dpi(c, 28))
        }
        sheet.addView(Ui.row(c).apply {
            addView(Ui.button(c, "Anulează", 0) { finish() })
            addView(LinearLayout(c), Ui.weight())
            addView(Ui.button(c, "Salvează", 1) { save() })
        }, Ui.full())

        timeH = bigDigit(c) { pickTime() }
        timeM = bigDigit(c) { pickTime() }
        sheet.addView(Ui.row(c, 4).apply {
            gravity = Gravity.CENTER
            addView(timeH); addView(Ui.text(c, ":", 72f, Ui.MUTED, Ui.cond)); addView(timeM)
        }, Ui.full())
        whenText = Ui.text(c, "", 15f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        sheet.addView(whenText, Ui.full())

        // days as round toggles inside one glass capsule
        val days = Ui.row(c).apply { background = Ui.glass(c); setPadding(Ui.dpi(c, 5), Ui.dpi(c, 5), Ui.dpi(c, 5), Ui.dpi(c, 5)) }
        dayValues.forEachIndexed { i, d ->
            val bit = 1 shl (d - 1)
            val btn = Button(c).apply {
                text = dayNames[i]; isAllCaps = false; textSize = 14f; typeface = Ui.bold; stateListAnimator = null
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0; setPadding(0, 0, 0, 0)
            }
            fun paint() {
                val on = a.days and bit != 0
                btn.background = if (on) Ui.lens(c, 999f, 0xFFFCEBB5.toInt(), Ui.WHEAT) else null
                btn.setTextColor(if (on) Ui.INK else Ui.MUTED)
                btn.contentDescription = listOf("Luni", "Marți", "Miercuri", "Joi", "Vineri", "Sâmbătă", "Duminică")[i] + if (on) ", aleasă" else ""
            }
            paint()
            btn.setOnClickListener { a.days = a.days xor bit; paint(); updateWhen() }
            days.addView(btn, LinearLayout.LayoutParams(0, Ui.dpi(c, 44), 1f))
        }
        sheet.addView(days, Ui.full())
        sheet.addView(Ui.text(c, "Fără zile alese, sună o singură dată.", 13f, Ui.MUTED).apply { setPadding(Ui.dpi(c, 6), 0, 0, 0) })

        val label = EditText(c).apply {
            hint = "Nume (de exemplu Fermă)"; setText(a.label); setTextColor(Ui.TEXT); setHintTextColor(0x99DCD6F5.toInt())
            typeface = Ui.body; textSize = 17f; background = Ui.glass(c); setPadding(Ui.dpi(c, 20), Ui.dpi(c, 14), Ui.dpi(c, 20), Ui.dpi(c, 14))
            setSingleLine()
        }
        sheet.addView(label, Ui.full())

        sheet.addView(title(c, "Cum o oprești"))
        sheet.addView(choices(c, listOf("Cu un buton" to "Pentru zilele ușoare", "Calcul" to "3 exerciții, ca 14 × 7 + 38", "Scuturi telefonul" to "De 30 de ori"),
            a.challenge) { a.challenge = it }, Ui.full())

        sheet.addView(title(c, "Răsărit pe ecran"))
        val dawnOpts = listOf(0, 10, 20, 30)
        sheet.addView(segmented(c, listOf("Fără", "10 min", "20 min", "30 min"), dawnOpts.indexOf(a.dawn).coerceAtLeast(0)) { a.dawn = dawnOpts[it] }, Ui.full())

        val snooze = Ui.column(c, 10).apply { background = Ui.glass(c, 28f); setPadding(Ui.dpi(c, 20), Ui.dpi(c, 16), Ui.dpi(c, 14), Ui.dpi(c, 16)) }
        snooze.addView(Ui.text(c, "Amânare", 19f, Ui.TEXT, Ui.bold))
        lateinit var snoozeHint: TextView
        snooze.addView(stepper(c, "Prima amânare", a.snooze, 1, 30, " min") { a.snooze = it; snoozeHint.text = halves() }, Ui.full())
        snoozeHint = Ui.text(c, halves(), 13f, Ui.MUTED)
        snooze.addView(snoozeHint)
        snooze.addView(stepper(c, "De câte ori", a.maxSnooze, 0, 10, "") { a.maxSnooze = it; snoozeHint.text = halves() }, Ui.full())
        sheet.addView(snooze, Ui.full())

        val sound = Ui.column(c).apply { background = Ui.glass(c, 28f) }
        soundText = Ui.text(c, "", 14f, Ui.MUTED)
        sound.addView(listRow(c, "Sunet", soundText) {
            startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, a.sound.takeIf { it.isNotEmpty() }?.let(Uri::parse)), 1)
        })
        sound.addView(Ui.button(c, "Alege un MP3 de pe telefon", 3) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 2)
        }.apply { setTextColor(Ui.WHEAT); gravity = Gravity.START or Gravity.CENTER_VERTICAL }, Ui.full())
        sound.addView(Ui.row(c, 12).apply {
            setPadding(Ui.dpi(c, 22), Ui.dpi(c, 12), Ui.dpi(c, 16), Ui.dpi(c, 14))
            addView(Ui.column(c).apply {
                addView(Ui.text(c, "Ești treaz?", 17f))
                addView(Ui.text(c, "Te întreabă la 5 min după oprire", 14f, Ui.MUTED))
            }, Ui.weight())
            addView(Ui.switch(c, a.wakeCheck, "Verificarea Ești treaz") { a.wakeCheck = it })
        }, Ui.full())
        sheet.addView(sound, Ui.full())

        if (!isNew) sheet.addView(Ui.button(c, "Șterge alarma", 0) {
            AlertDialog.Builder(c).setMessage("Ștergi alarma de la ${Sched.hm(a.hour, a.minute)}?")
                .setPositiveButton("Șterge") { _, _ -> Sched.cancel(c, a.id); Store.remove(c, a.id); finish() }
                .setNegativeButton("Nu", null).show()
        }.apply { setTextColor(0xFFFFB48F.toInt()) }, Ui.full())

        val scroll = ScrollView(c).apply {
            background = Ui.background(c); isVerticalScrollBarEnabled = false
            addView(LinearLayout(c).apply {
                setPadding(Ui.dpi(c, 8), Ui.dpi(c, 48), Ui.dpi(c, 8), Ui.dpi(c, 24))
                addView(sheet, Ui.full())
            })
        }
        setContentView(scroll)
        labelField = label
        updateTime(); updateSound()
    }

    private lateinit var labelField: EditText

    private fun halves(): String {
        val steps = (0 until a.maxSnooze).map { maxOf(1, a.snooze shr it) }
        return if (steps.isEmpty()) "Fără amânare" else "Amânări: " + steps.joinToString(", ") { "$it min" }
    }

    private fun bigDigit(c: Context, onClick: () -> Unit) = Button(c).apply {
        textSize = 84f; typeface = Ui.cond; setTextColor(Ui.WHEAT); isAllCaps = false; stateListAnimator = null
        background = Ui.lens(c, 28f, 0x38FFFFFF, 0x0FFFFFFF); setPadding(Ui.dpi(c, 14), 0, Ui.dpi(c, 14), 0)
        includeFontPadding = false; setOnClickListener { onClick() }
    }

    private fun title(c: Context, s: String) = Ui.text(c, s, 19f, Ui.TEXT, Ui.bold).apply { setPadding(Ui.dpi(c, 6), Ui.dpi(c, 6), 0, 0) }

    private fun pickTime() = TimePickerDialog(this, { _, h, m -> a.hour = h; a.minute = m; updateTime() }, a.hour, a.minute, true).show()

    private fun updateTime() {
        timeH.text = "%02d".format(a.hour); timeM.text = "%02d".format(a.minute)
        timeH.contentDescription = "Ora: ${a.hour}"; timeM.contentDescription = "Minutul: ${a.minute}"
        updateWhen()
    }

    private fun updateWhen() {
        val r = Sched.nextRing(a) ?: run { whenText.text = ""; return }
        val mins = (r - System.currentTimeMillis()) / 60_000
        whenText.text = "Sună peste ${mins / 60} h ${mins % 60} min"
    }

    private fun updateSound() {
        soundText.text = if (a.sound.isEmpty()) "Sunetul implicit al telefonului"
        else runCatching { RingtoneManager.getRingtone(this, Uri.parse(a.sound))?.getTitle(this) }.getOrNull() ?: "Ales de tine"
    }

    private fun choices(c: Context, opts: List<Pair<String, String>>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val box = Ui.column(c, 4).apply { background = Ui.glass(c, 28f); setPadding(Ui.dpi(c, 6), Ui.dpi(c, 6), Ui.dpi(c, 6), Ui.dpi(c, 6)) }
        var sel = selected
        val rows = opts.mapIndexed { i, (t, s) ->
            Ui.column(c).apply {
                setPadding(Ui.dpi(c, 16), Ui.dpi(c, 12), Ui.dpi(c, 16), Ui.dpi(c, 12))
                addView(Ui.text(c, t, 17f, Ui.TEXT, Ui.bold)); addView(Ui.text(c, s, 14f, Ui.MUTED))
                isClickable = true; isFocusable = true
            }
        }
        fun paint() = rows.forEachIndexed { i, r ->
            r.background = if (i == sel) Ui.lens(c, 22f, 0x42FFFFFF, 0x14FFFFFF) else null
            r.contentDescription = opts[i].first + if (i == sel) ", ales" else ""
        }
        rows.forEachIndexed { i, r -> r.setOnClickListener { sel = i; onPick(i); paint() }; box.addView(r, Ui.full()) }
        paint()
        return box
    }

    private fun segmented(c: Context, opts: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val box = Ui.row(c, 4).apply { background = Ui.glass(c); setPadding(Ui.dpi(c, 5), Ui.dpi(c, 5), Ui.dpi(c, 5), Ui.dpi(c, 5)) }
        var sel = selected
        val btns = opts.map { t ->
            Button(c).apply { text = t; isAllCaps = false; textSize = 15f; typeface = Ui.bold; stateListAnimator = null; minHeight = 0; minimumHeight = 0 }
        }
        fun paint() = btns.forEachIndexed { i, b ->
            b.background = if (i == sel) Ui.lens(c, 999f, 0xE6FFFFFF.toInt(), 0x99FFFFFF.toInt()) else null
            b.setTextColor(if (i == sel) Ui.INK else Ui.MUTED)
        }
        btns.forEachIndexed { i, b -> b.setOnClickListener { sel = i; onPick(i); paint() }; box.addView(b, LinearLayout.LayoutParams(0, Ui.dpi(c, 42), 1f)) }
        paint()
        return box
    }

    private fun stepper(c: Context, label: String, start: Int, min: Int, max: Int, unit: String, onChange: (Int) -> Unit): LinearLayout {
        var v = start
        val value = Ui.text(c, "$v$unit", 24f, Ui.TEXT, Ui.cond).apply { gravity = Gravity.CENTER; minWidth = Ui.dpi(c, 64) }
        fun step(d: Int) { v = (v + d).coerceIn(min, max); value.text = "$v$unit"; onChange(v) }
        return Ui.row(c).apply {
            addView(Ui.text(c, label, 17f), Ui.weight())
            addView(Ui.row(c).apply {
                background = Ui.glass(c); setPadding(Ui.dpi(c, 4), Ui.dpi(c, 2), Ui.dpi(c, 4), Ui.dpi(c, 2))
                addView(Ui.button(c, "−", 3) { step(-1) }.apply { setTextColor(Ui.TEXT); textSize = 22f; contentDescription = "Mai puțin"; setPadding(Ui.dpi(c, 14), 0, Ui.dpi(c, 14), 0) })
                addView(value)
                addView(Ui.button(c, "+", 3) { step(1) }.apply { setTextColor(Ui.TEXT); textSize = 22f; contentDescription = "Mai mult"; setPadding(Ui.dpi(c, 14), 0, Ui.dpi(c, 14), 0) })
            })
        }
    }

    private fun listRow(c: Context, t: String, sub: TextView, onClick: () -> Unit) = Ui.row(c).apply {
        setPadding(Ui.dpi(c, 22), Ui.dpi(c, 14), Ui.dpi(c, 20), Ui.dpi(c, 14))
        addView(Ui.column(c).apply { addView(Ui.text(c, t, 17f)); addView(sub) }, Ui.weight())
        addView(Ui.text(c, "›", 24f, Ui.MUTED))
        isClickable = true; isFocusable = true; setOnClickListener { onClick() }
    }

    private fun save() {
        a.label = labelField.text.toString().trim()
        a.enabled = true
        Store.put(this, a); Sched.schedule(this, a)
        Sched.nextRing(a)?.let {
            val mins = (it - System.currentTimeMillis()) / 60_000
            Toast.makeText(this, "Sună peste ${mins / 60} h ${mins % 60} min", Toast.LENGTH_LONG).show()
        }
        finish()
    }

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
        a.sound = uri?.toString() ?: ""
        updateSound()
    }
}
