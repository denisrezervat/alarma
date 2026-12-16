package ro.massive.alarma

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Liquid glass, night palette (see the "Liquid glass" page of the design canvas). */
object Ui {
    const val NIGHT = 0xFF120F2A.toInt()
    const val NIGHT2 = 0xFF241E52.toInt()
    const val TEXT = 0xFFF4F0FF.toInt()
    const val MUTED = 0xFFDCD6F5.toInt()
    const val WHEAT = 0xFFF1D27A.toInt()
    const val SUN = 0xFFFF9E6B.toInt()
    const val SUN_LIGHT = 0xFFFFE0C9.toInt()
    const val INK = 0xFF120F2A.toInt()

    lateinit var cond: Typeface
    lateinit var body: Typeface
    lateinit var bold: Typeface

    fun init(a: Activity) {
        cond = a.resources.getFont(R.font.barlow_condensed_semibold)
        body = a.resources.getFont(R.font.barlow_regular)
        bold = a.resources.getFont(R.font.barlow_semibold)
        a.window.statusBarColor = Color.TRANSPARENT
        a.window.navigationBarColor = Color.TRANSPARENT
        a.window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        a.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun dpi(c: Context, v: Int) = dp(c, v.toFloat()).toInt()

    private fun radial(c: Context, color: Int, cx: Float, cy: Float, r: Float) = GradientDrawable().apply {
        gradientType = GradientDrawable.RADIAL_GRADIENT
        colors = intArrayOf(color, color and 0x00FFFFFF)
        setGradientCenter(cx, cy)
        gradientRadius = dp(c, r)
    }

    /** Night sky with a teal and violet aurora, so the glass has something to refract. */
    fun background(c: Context): Drawable = LayerDrawable(arrayOf(
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(NIGHT, 0xFF1A1640.toInt(), NIGHT2)),
        radial(c, 0x613FD0C9, 0.1f, 0.3f, 320f),
        radial(c, 0x669660FF, 0.85f, 0.55f, 300f),
        radial(c, 0x38F4F0FF, 0.85f, 0.06f, 220f),
    ))

    fun glass(c: Context, radius: Float = 999f): Drawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x2EFFFFFF, 0x0DFFFFFF, 0x1AFFFFFF)).apply {
            cornerRadius = dp(c, radius); setStroke(dpi(c, 1), 0x3DFFFFFF)
        }

    fun lens(c: Context, radius: Float = 999f, from: Int = 0x6BFFFFFF, to: Int = 0x29FFFFFF): Drawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)).apply {
            cornerRadius = dp(c, radius); setStroke(dpi(c, 1), 0x80FFFFFF.toInt())
        }

    fun sun(c: Context, radius: Float = 999f) = lens(c, radius, SUN_LIGHT, SUN)

    fun text(c: Context, s: String, sp: Float, color: Int = TEXT, tf: Typeface = body) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color); typeface = tf
    }

    /** style: 0 glass, 1 sun (primary), 2 white lens (strong), 3 plain text */
    fun button(c: Context, s: String, style: Int, onClick: () -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 17f; typeface = bold; stateListAnimator = null
        minHeight = dpi(c, 52); minimumHeight = dpi(c, 52)
        setPadding(dpi(c, 22), 0, dpi(c, 22), 0)
        when (style) {
            0 -> { background = glass(c); setTextColor(TEXT) }
            1 -> { background = sun(c); setTextColor(INK) }
            2 -> { background = lens(c, 999f, 0xFFFFFFFF.toInt(), 0xFFFFE7CF.toInt()); setTextColor(0xFF2A1406.toInt()) }
            else -> { background = null; setTextColor(MUTED) }
        }
        setOnClickListener { onClick() }
    }

    fun switch(c: Context, on: Boolean, label: String, onChange: (Boolean) -> Unit) = Switch(c).apply {
        isChecked = on; contentDescription = label
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        trackTintList = ColorStateList(states, intArrayOf(SUN, 0x40FFFFFF))
        thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, 0xFFE8E4F8.toInt()))
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    fun column(c: Context, gapDp: Int = 0) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        if (gapDp > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = space(c, gapDp) }
    }

    fun row(c: Context, gapDp: Int = 0) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        if (gapDp > 0) { showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE; dividerDrawable = space(c, gapDp) }
    }

    private fun space(c: Context, d: Int) = GradientDrawable().apply { setSize(dpi(c, d), dpi(c, d)); setColor(0) }

    fun wrap() = LinearLayout.LayoutParams(-2, -2)
    fun full() = LinearLayout.LayoutParams(-1, -2)
    fun weight() = LinearLayout.LayoutParams(0, -2, 1f)
}

/** Hours slept per night, last 7 nights, with an 8 h guide line. */
class BarsView(c: Context, private val hours: List<Float>, private val labels: List<String>) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { contentDescription = "Somn pe ultimele nopți: " + hours.joinToString { "%.1f h".format(it) } }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), Ui.dpi(context, 130))
    override fun onDraw(cv: Canvas) {
        val n = 7; val lab = Ui.dp(context, 18f); val top = Ui.dp(context, 6f)
        val bw = width / (n * 1.6f); val gap = (width - bw * n) / (n - 1)
        val scale = (height - lab - top) / 10f
        p.color = 0x40FFFFFF; p.strokeWidth = Ui.dp(context, 1f)
        val y8 = height - lab - 8 * scale
        cv.drawLine(0f, y8, width.toFloat(), y8, p)
        p.textSize = Ui.dp(context, 12f); p.typeface = Ui.body; p.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            val v = hours.getOrNull(i) ?: continue
            val x = i * (bw + gap)
            p.shader = LinearGradient(0f, top, 0f, height - lab, Ui.SUN_LIGHT, Ui.SUN, Shader.TileMode.CLAMP)
            cv.drawRoundRect(RectF(x, height - lab - v.coerceIn(0.2f, 10f) * scale, x + bw, height - lab), bw / 2, bw / 2, p)
            p.shader = null; p.color = Ui.MUTED
            cv.drawText(labels.getOrElse(i) { "" }, x + bw / 2, height - Ui.dp(context, 3f), p)
        }
    }
}

/** Movement per minute through the night: calm stays low, restless rises. */
class SparkView(c: Context, private val moves: List<Int>) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    init { contentDescription = "Mișcarea din timpul nopții" }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), Ui.dpi(context, 56))
    override fun onDraw(cv: Canvas) {
        if (moves.size < 2) return
        val max = maxOf(moves.max(), SleepLogic.MOVE * 3).toFloat()
        val path = Path()
        moves.forEachIndexed { i, m ->
            val x = i * width / (moves.size - 1f); val y = height - 2 - m.coerceAtMost(max.toInt()) / max * (height - 4)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        p.strokeWidth = Ui.dp(context, 2f); p.color = Ui.WHEAT
        cv.drawPath(path, p)
    }
}

/** Arc of the night that has passed, for the bedside clock. */
class RingView(c: Context) : View(c) {
    var progress = 0f
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(cv: Canvas) {
        val s = Ui.dp(context, 10f); p.strokeWidth = s
        val r = RectF(s, s, width - s, height - s)
        p.color = 0xFF2A1214.toInt(); cv.drawArc(r, 0f, 360f, false, p)
        p.color = 0xFF9E3B34.toInt(); cv.drawArc(r, -90f, 360f * progress.coerceIn(0f, 1f), false, p)
    }
}

/** Dawn sky behind the ringing screen: night violet to sunrise, sun rising from the field. */
class DawnView(c: Context) : View(c) {
    var progress = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun mix(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    override fun onDraw(cv: Canvas) {
        val t = progress; val w = width.toFloat(); val h = height.toFloat()
        val top = if (t < .5f) mix(0xFF120F2A.toInt(), 0xFF3B2A6A.toInt(), t * 2) else mix(0xFF3B2A6A.toInt(), 0xFF8AA8E0.toInt(), t * 2 - 1)
        val mid = if (t < .5f) mix(0xFF2A1F5E.toInt(), 0xFFB04A7A.toInt(), t * 2) else mix(0xFFB04A7A.toInt(), 0xFFFFB48A.toInt(), t * 2 - 1)
        p.shader = LinearGradient(0f, 0f, 0f, h * .8f, top, mid, Shader.TileMode.CLAMP); cv.drawRect(0f, 0f, w, h, p)
        val horizon = h * .72f; val sr = w * .3f; val sy = horizon + sr * .6f - t * h * .22f
        p.shader = RadialGradient(w / 2, sy, sr, intArrayOf(0xFFFFF0D2.toInt(), 0xFFFFB27A.toInt(), 0x00FF9E6B), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        p.alpha = (80 + 175 * t).toInt(); cv.drawCircle(w / 2, sy, sr, p); p.alpha = 255
        p.shader = null; p.color = mix(0xFF0B0920.toInt(), 0xFF3A2620.toInt(), t)
        val land = Path().apply {
            moveTo(0f, horizon + h * .02f); cubicTo(w * .2f, horizon - h * .02f, w * .38f, horizon, w * .52f, horizon + h * .01f)
            cubicTo(w * .7f, horizon + h * .02f, w * .85f, horizon - h * .02f, w, horizon - h * .01f); lineTo(w, h); lineTo(0f, h); close()
        }
        cv.drawPath(land, p)
    }
}
