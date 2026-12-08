package org.darkbloom.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.max

class KeyboardView(context: Context, private val actions: Actions) : View(context) {

    interface Actions {
        fun onKey(value: String)
        fun onBackspace()
        fun onEnter()
        fun onSuggestion(word: String)
        fun onHide()
    }

    private enum class Type { LETTER, SHIFT, BACKSPACE, SYMBOLS, EMOJI, COMMA, SPACE, PERIOD, ENTER, SUGGESTION, SPARKLE, COLLAPSE }

    private class Key(val type: Type, val label: String = "", val alt: String? = null, val index: Int = 0) {
        val rect = RectF()
        var shader: Shader? = null
    }

    // Единый список клавиш: по нему и рисуем, и ловим нажатия (раньше координаты считались в двух местах)
    private val keys = ArrayList<Key>()
    private val barRect = RectF()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val ui = Handler(Looper.getMainLooper())

    private val letterRows = listOf("ЙЦУКЕНГШЩЗХ", "ФЫВАПРОЛДЖЭ", "ЯЧСМИТЬБЮ")
    private val alternates = mapOf('Е' to "Ё", 'Ь' to "Ъ")
    private val suggestions = listOf("Привет!", "Как дела?", "Отлично!")
    private val language = "Русский"

    private var caps = 1 // 0 = выкл, 1 = на одну букву, 2 = caps lock
    private var lastShiftTap = 0L

    private var activeKey: Key? = null
    private var startKey: Key? = null
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var consumed = false
    private val trace = StringBuilder()

    private val bg = 0xff101116.toInt()
    private val barColor = 0xff1a1b23.toInt()
    private val key = 0xff22232d.toInt()
    private val keyPressed = 0xff34364a.toInt()
    private val white = 0xffe8e8f1.toInt()
    private val hint = 0xffa5a7bf.toInt()
    private val accent = 0xff777bff.toInt()

    private val longPress = Runnable {
        val k = activeKey ?: return@Runnable
        val alt = k.alt ?: return@Runnable
        consumed = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        actions.onKey(cased(alt))
        if (caps == 1) caps = 0
        invalidate()
    }

    private val repeatBackspace = object : Runnable {
        override fun run() {
            actions.onBackspace()
            ui.postDelayed(this, 45)
        }
    }

    fun resetShift() {
        caps = 1
        invalidate()
    }

    // ГЛАВНЫЙ ФИКС: без onMeasure View при WRAP_CONTENT занимает весь экран.
    // InputMethodService игнорирует layoutParams из onCreateInputView, поэтому высоту задаём здесь.
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val h = ((if (land) 220 else 286) * resources.displayMetrics.density).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) buildLayout(w.toFloat(), h.toFloat())
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelTimers()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun cased(s: String) = if (caps != 0) s else s.lowercase()

    private fun buildLayout(w: Float, h: Float) {
        keys.clear()
        val gap = dp(5f)
        val barTop = h * .03f
        val barH = h * .13f
        barRect.set(gap, barTop, w - gap, barTop + barH)

        keys += Key(Type.SPARKLE).apply { rect.set(gap, barTop, w * .13f, barTop + barH) }
        val start = w * .13f
        val seg = w * .75f / 3f
        suggestions.forEachIndexed { i, s ->
            keys += Key(Type.SUGGESTION, s, index = i).apply { rect.set(start + i * seg, barTop, start + (i + 1) * seg, barTop + barH) }
        }
        keys += Key(Type.COLLAPSE, "⌄").apply { rect.set(w * .88f, barTop, w - gap, barTop + barH) }

        val keyTop = barTop + barH + gap * 1.5f
        val rowH = (h - keyTop - h * .02f - gap * 3f) / 4f

        fun row(index: Int, items: List<Pair<Key, Float>>) {
            val y = keyTop + index * (rowH + gap)
            val unit = (w - gap * (items.size + 1)) / items.map { it.second }.sum()
            var x = gap
            for ((k, weight) in items) {
                val kw = weight * unit
                k.rect.set(x, y, x + kw, y + rowH)
                k.shader = when (k.type) {
                    Type.SPACE -> LinearGradient(x, y, x + kw, y + rowH, intArrayOf(0xff7566ec.toInt(), 0xff393d9e.toInt(), 0xff777bff.toInt()), null, Shader.TileMode.CLAMP)
                    Type.ENTER, Type.SHIFT -> LinearGradient(x, y, x + kw, y + rowH, intArrayOf(0xff856aff.toInt(), accent, 0xff5054d9.toInt()), null, Shader.TileMode.CLAMP)
                    else -> null
                }
                keys += k
                x += kw + gap
            }
        }

        fun letters(i: Int) = letterRows[i].map { ch -> Key(Type.LETTER, ch.toString(), alternates[ch]) to 1f }

        row(0, letters(0))
        row(1, letters(1))
        row(2, listOf(Key(Type.SHIFT, "⇧") to 1.45f) + letters(2) + listOf(Key(Type.BACKSPACE, "⌫") to 1.45f))
        row(3, listOf(
            Key(Type.SYMBOLS, "?123") to 1.55f,
            Key(Type.EMOJI, "☻") to 1.1f,
            Key(Type.COMMA, ",") to .9f,
            Key(Type.SPACE) to 4.25f,
            Key(Type.PERIOD, ".") to .9f,
            Key(Type.ENTER, "↵") to 1.65f
        ))
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(bg)
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = barColor
        c.drawRoundRect(barRect, barRect.height() / 2, barRect.height() / 2, p)
        for (k in keys) drawKey(c, k)
    }

    private fun drawKey(c: Canvas, k: Key) {
        val r = k.rect
        val cx = r.centerX()
        val cy = r.centerY()
        when (k.type) {
            Type.SPARKLE -> text(c, "✦", cx, cy, accent, 24f)
            Type.COLLAPSE -> text(c, k.label, cx, cy, white, 25f)
            Type.SUGGESTION -> {
                if (k.index > 0) {
                    p.shader = null
                    p.color = 0x33ffffff
                    c.drawRect(r.left, r.top + r.height() * .25f, r.left + dp(1f), r.bottom - r.height() * .25f, p)
                }
                text(c, k.label, cx, cy, if (k === activeKey) accent else white, 19f)
            }
            else -> drawButton(c, k)
        }
    }

    private fun drawButton(c: Canvas, k: Key) {
        val r = k.rect
        val cx = r.centerX()
        val cy = r.centerY()
        val pressed = k === activeKey
        val radius = r.height() * .25f
        val gradient = when (k.type) {
            Type.SPACE, Type.ENTER -> true
            Type.SHIFT -> caps != 0
            else -> false
        }
        p.shader = if (gradient) k.shader else null
        p.color = if (gradient) accent else if (pressed) keyPressed else key
        c.drawRoundRect(r, radius, radius, p)
        p.shader = null
        if (gradient && pressed) {
            p.color = 0x33ffffff
            c.drawRoundRect(r, radius, radius, p)
        }
        when (k.type) {
            Type.LETTER -> {
                text(c, cased(k.label), cx, cy, white, 26f)
                k.alt?.let { text(c, cased(it), r.right - r.width() * .2f, r.top + r.height() * .28f, hint, 12f) }
            }
            Type.SPACE -> text(c, language, cx, cy, 0xffd5d6f2.toInt(), 17f)
            Type.SHIFT -> {
                text(c, "⇧", cx, cy, if (caps != 0) white else accent, 26f)
                if (caps == 2) {
                    p.color = white
                    c.drawRect(cx - r.width() * .12f, r.bottom - r.height() * .2f, cx + r.width() * .12f, r.bottom - r.height() * .2f + dp(2f), p)
                }
            }
            Type.COMMA, Type.PERIOD -> text(c, k.label, cx, cy, white, 26f)
            else -> text(c, k.label, cx, cy, white, 22f)
        }
    }

    private fun text(c: Canvas, value: String, x: Float, cy: Float, color: Int, size: Float) {
        p.shader = null
        p.color = color
        p.textSize = sp(size)
        val fm = p.fontMetrics
        c.drawText(value, x, cy - (fm.ascent + fm.descent) / 2f, p)
    }

    // Ближайшая клавиша: промахи по щелям между клавишами больше не теряются
    private fun findKey(x: Float, y: Float): Key? {
        var best: Key? = null
        var bestD = Float.MAX_VALUE
        for (k in keys) {
            val r = k.rect
            val dx = max(max(r.left - x, x - r.right), 0f)
            val dy = max(max(r.top - y, y - r.bottom), 0f)
            val d = hypot(dx, dy)
            if (d < bestD) { bestD = d; best = k }
        }
        return if (bestD <= dp(24f)) best else null
    }

    private fun cancelTimers() {
        ui.removeCallbacks(longPress)
        ui.removeCallbacks(repeatBackspace)
    }

    private fun press(k: Key?) {
        cancelTimers()
        activeKey = k
        consumed = false
        if (k?.type == Type.LETTER && k.alt != null) ui.postDelayed(longPress, 350)
        if (k?.type == Type.BACKSPACE) {
            actions.onBackspace()
            consumed = true
            ui.postDelayed(repeatBackspace, 400)
        }
        invalidate()
    }

    private fun addPoint(e: MotionEvent) {
        if (trace.length < 8000) trace.append(e.x.toInt()).append(',').append(e.y.toInt()).append(';')
    }

    private fun fire(k: Key) {
        when (k.type) {
            Type.LETTER -> {
                actions.onKey(cased(k.label))
                if (caps == 1) caps = 0
            }
            Type.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                caps = when {
                    caps == 2 -> 0
                    caps == 1 && now - lastShiftTap < 350 -> 2
                    caps == 1 -> 0
                    else -> 1
                }
                lastShiftTap = now
            }
            Type.COMMA -> actions.onKey(",")
            Type.PERIOD -> actions.onKey(".")
            Type.SPACE -> actions.onKey(" ")
            Type.ENTER -> actions.onEnter()
            Type.SUGGESTION -> actions.onSuggestion(suggestions[k.index])
            Type.COLLAPSE -> actions.onHide()
            else -> Unit // BACKSPACE уже сработал на нажатие; ?123 и эмодзи пока не реализованы
        }
    }

    private fun reset() {
        activeKey = null
        startKey = null
        swiping = false
        consumed = false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                swiping = false
                trace.setLength(0)
                addPoint(e)
                startKey = findKey(e.x, e.y)
                press(startKey)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            MotionEvent.ACTION_MOVE -> {
                addPoint(e)
                if (!swiping) {
                    val far = hypot(e.x - downX, e.y - downY) > dp(40f)
                    val now = findKey(e.x, e.y)
                    if (far && startKey?.type == Type.LETTER && now?.type == Type.LETTER) {
                        swiping = true
                        cancelTimers()
                        activeKey = null
                        invalidate()
                    } else if (now !== activeKey) {
                        press(now)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                cancelTimers()
                val k = activeKey
                if (swiping) {
                    val word = runCatching { NativeEngine.swipe(trace.toString().removeSuffix(";")) }.getOrNull()
                    if (!word.isNullOrEmpty()) actions.onSuggestion(word)
                } else if (k != null && !consumed) {
                    fire(k)
                }
                reset()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelTimers()
                reset()
                invalidate()
            }
        }
        return true
    }
}
