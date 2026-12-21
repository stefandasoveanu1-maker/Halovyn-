package app.halovyn.visualizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

class WaveView : View {
    constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
        paint.setStyle(Paint.Style.FILL)
        readDensity()
    }
    private fun readDensity() {
        var density: Float = 1f
        try {
            density = getResources().getDisplayMetrics().density
        } catch (ignored: RuntimeException) {
        }
        dp = if (density > 0f && !density.isNaN()) density else 1f
    }
    // Activitatea nu se recreează la schimbarea densității (pliabile, „Mărimea afișării”, ecran extern).
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        readDensity()
        hintKey = null
        invalidate()
    }
    // Pixeli pe dp: marginile, colțurile și liniile se văd la fel pe ecrane mici, pe telefoane
    // cu densitate mare și pe tablete (înainte erau pixeli ficși, prea subțiri pe ecranele dense).
    private var dp: Float = 1f
    var mode: Int = 0
    var detail = 1
    var color = 0xFFD6D8E0.toInt()
    // Tema în degrade (WaveTheme); 0 = culoarea simplă de mai sus.
    var theme: Int = WaveTheme.NONE
        set(value) {
            var next: Int = WaveTheme.valid(value)
            if (next != field) {
                field = next
                shader = null
                invalidate()
            }
        }
    // Degradeul se face o singură dată pentru mărimea, modul și tema curentă, nu la fiecare cadru
    // (fără alocări în onDraw pe telefoanele lente pe 32 de biți și cu 1-2 GB RAM).
    private var shader: Shader? = null
    private var shaderW: Float = -1f
    private var shaderH: Float = -1f
    private var shaderMode: Int = -1
    var battery: Boolean = false
    var thick: Boolean = false
    var calm: Boolean = false
    var mirror: Boolean = false
    var still: Boolean = false
    var playing: Boolean = false
    var hint = ""
    private val bands = FloatArray(48)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val circlePath = Path()
    private var frame: Int = 0
    private var idle = true
    private var breathT: Float = 0f
    fun push(next: FloatArray?) {
        if (next == null) {
            return
        }
        if (android.os.Looper.getMainLooper() === android.os.Looper.myLooper()) {
            apply(next!!)
            return
        }
        var n: Int = Math.min(bands.size, next.size)
        var copy: FloatArray = FloatArray(n)
        System.arraycopy(next, 0, copy, 0, n)
        post({ apply(copy) })
    }
    private fun apply(next: FloatArray) {
        var n: Int = Math.min(bands.size, next.size)
        var moving: Boolean = playing
        for (i in 0 until n) {
            var target: Float = Math.max(0f, Math.min(1f, next[i]))
            var current: Float = bands[i]
            var k: Float = if (target > current) 0.62f else 0.28f
            bands[i] = current + (target - current) * k
            if (bands[i] > 0.04f) {
                moving = true
            }
        }
        if (!moving && idle) {
            return
        }
        idle = !moving && !playing
        if (battery && playing && ((frame++ and 1)) == 1) {
            return
        }
        postInvalidateOnAnimation()
    }
    fun rest() {
        playing = false
        push(bands)
    }
    override fun onDraw(canvas: Canvas) {
        var w: Float = getWidth().toFloat()
        var h: Float = getHeight().toFloat()
        if (w < (2).toFloat() || h < (2).toFloat()) {
            return
        }
        if (playing) {
            // Timpul se reia după o perioadă întreagă a undei, nu la 2 s: barele nu mai sar.
            breathT = Breath.seconds(System.nanoTime())
        }
        paint.setColor(0xFF050506.toInt())
        paint.setAlpha(255)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.setColor(color)
        paint.setShader(themeShader(w, h))
        try {
            if (mode == 1) {
                drawCircle(canvas, w, h)
            } else if (mode == 2) {
                drawRings(canvas, w, h)
            } else {
                drawBars(canvas, w, h)
            }
        } finally {
            paint.setShader(null)
        }
        drawHint(canvas, w, h)
    }
    private fun themeShader(w: Float, h: Float): Shader? {
        if (!WaveTheme.on(theme)) {
            return null
        }
        var cached: Shader? = shader
        if (cached != null && w == shaderW && h == shaderH && mode == shaderMode) {
            return cached
        }
        var first: Int = WaveTheme.start(theme, color)
        var last: Int = WaveTheme.end(theme, color)
        var cx: Float = w / 2f
        var cy: Float = h * 0.48f
        var made: Shader
        if (mode == 1) {
            // Cercul: degradeul face înconjurul și se întoarce la prima culoare, fără tăietură.
            made = android.graphics.SweepGradient(cx, cy, intArrayOf(first, last, first), null)
        } else if (mode == 2) {
            made = android.graphics.RadialGradient(cx, cy, Math.max(1f, Math.min(w, h) * 0.55f), first, last, Shader.TileMode.CLAMP)
        } else {
            made = android.graphics.LinearGradient(0f, 0f, w, 0f, first, last, Shader.TileMode.CLAMP)
        }
        shader = made
        shaderW = w
        shaderH = h
        shaderMode = mode
        return made
    }
    // Indiciul se rupe pe rânduri doar când se schimbă textul, mărimea zonei sau fontul
    // din sistem, nu la fiecare cadru (fără alocări în onDraw pe telefoanele slabe).
    private var hintKey: String? = null
    private var hintW: Float = -1f
    private var hintH: Float = -1f
    private var hintScale: Float = -1f
    private var hintLines: java.util.ArrayList<String> = java.util.ArrayList()
    private var hintSize: Float = 0f
    private var hintWidest: Float = 0f
    private fun sp(value: Float): Float {
        // applyDimension respectă și scalarea neliniară a fonturilor mari de pe Android 14+.
        return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics())
    }
    private fun layoutHint(w: Float, h: Float) {
        var scale: Float = getResources().getConfiguration().fontScale
        if (hint == hintKey && w == hintW && h == hintH && scale == hintScale) {
            return
        }
        hintKey = hint
        hintW = w
        hintH = h
        hintScale = scale
        var max: Float = Math.max(1f, w - 32f * dp)
        var floor: Float = sp(12f)
        var size: Float = HintWrap.size(h, sp(15f), sp(26f))
        paint.setTextSize(size)
        var lines: java.util.ArrayList<String> = HintWrap.lines(hint, max) { paint.measureText(it) }
        while (lines.size > HintWrap.MAX_LINES && size > floor) {
            size = Math.max(floor, size - Math.max(1f, sp(1f)))
            paint.setTextSize(size)
            lines = HintWrap.lines(hint, max) { paint.measureText(it) }
        }
        var widest: Float = 0f
        for (i in 0 until lines.size) {
            widest = Math.max(widest, paint.measureText(lines.get(i)))
        }
        hintLines = lines
        hintSize = size
        hintWidest = widest
    }
    private fun drawHint(canvas: Canvas, w: Float, h: Float) {
        if (hint.isEmpty()) {
            return
        }
        layoutHint(w, h)
        var lines: java.util.ArrayList<String> = hintLines
        if (lines.isEmpty()) {
            return
        }
        paint.setStyle(Paint.Style.FILL)
        paint.setTextAlign(Paint.Align.CENTER)
        paint.setTextSize(hintSize)
        var lineH: Float = hintSize * 1.25f
        var top: Float = h * 0.5f - lineH * (lines.size).toFloat() * 0.5f
        var pad: Float = Math.max(6f * dp, hintSize * 0.5f)
        paint.setColor(0xCC050506.toInt())
        rect.set(w * 0.5f - hintWidest * 0.5f - pad, top - pad * 0.6f, w * 0.5f + hintWidest * 0.5f + pad, top + lineH * (lines.size).toFloat() + pad * 0.5f)
        canvas.drawRoundRect(rect, 6f * dp, 6f * dp, paint)
        paint.setColor(WaveTheme.start(theme, color))
        paint.setAlpha(230)
        var y: Float = top + hintSize
        for (i in 0 until lines.size) {
            canvas.drawText(lines.get(i), w * 0.5f, y, paint)
            y += lineH
        }
        paint.setTextAlign(Paint.Align.LEFT)
        paint.setAlpha(255)
    }
    private fun levelAt(index: Int, count: Int): Float {
        var level: Float = bands[Math.min(bands.size - 1, index * bands.size / count)]
        if (!playing) {
            return level
        }
        if (still && level <= 0.12f) {
            return level
        }
        var breath: Float = (if (calm) 0.04f else 0.16f) + 0.1f * Breath.wave(breathT, index)
        return Math.max(level, if (level > 0.12f) level else breath)
    }
    private fun drawBars(canvas: Canvas, w: Float, h: Float) {
        var count: Int = if (detail == 0) 16 else if (detail == 2) 40 else 28
        if (thick) {
            count = Math.max(8, count / 2)
        }
        var gap: Float = w * 0.01f
        var bw: Float = (w - gap * ((count + 1)).toFloat()) / (count).toFloat()
        var floor: Float = h * 0.9f
        paint.setAlpha(210)
        for (i in 0 until count) {
            var level: Float = levelAt(i, count)
            var bh: Float = Math.max(h * 0.045f, level * h * 0.78f)
            var left: Float = gap + (i).toFloat() * (bw + gap)
            if (mirror) {
                var mid: Float = h * 0.5f
                var half: Float = Math.max(h * 0.02f, level * h * 0.38f)
                rect.set(left, mid - half, left + bw, mid + half)
            } else {
                rect.set(left, floor - bh, left + bw, floor)
            }
            canvas.drawRoundRect(rect, bw / 2f, bw / 2f, paint)
        }
        paint.setAlpha(255)
    }
    private fun drawCircle(canvas: Canvas, w: Float, h: Float) {
        var cx: Float = w / 2f
        var cy: Float = h * 0.48f
        var radius: Float = Math.min(w, h) * 0.18f
        var side: Float = Math.min(w, h)
        var stroke: Float = Math.max(Math.max(3f, dp), Math.min(Math.max(8f, 3f * dp), w * 0.006f))
        circlePath.rewind()
        circlePath.addCircle(cx, cy, radius, Path.Direction.CW)
        var count: Int = 32
        for (i in 0 until count) {
            var angle: Double = (-Math.PI / 2 + i * Math.PI * 2 / count).toDouble()
            var level: Float = levelAt(i, count)
            var inner: Float = radius + 3f * dp
            var outer: Float = inner + 6f * dp + level * side * 0.22f
            circlePath.moveTo(cx + (Math.cos(angle)).toFloat() * inner, cy + (Math.sin(angle)).toFloat() * inner)
            circlePath.lineTo(cx + (Math.cos(angle)).toFloat() * outer, cy + (Math.sin(angle)).toFloat() * outer)
        }
        paint.setStyle(Paint.Style.STROKE)
        paint.setStrokeWidth(stroke)
        paint.setStrokeCap(Paint.Cap.BUTT)
        paint.setAlpha(220)
        canvas.drawPath(circlePath, paint)
        paint.setStyle(Paint.Style.FILL)
        paint.setAlpha(255)
    }
    private fun drawRings(canvas: Canvas, w: Float, h: Float) {
        var cx: Float = w / 2f
        var cy: Float = h * 0.48f
        paint.setStyle(Paint.Style.STROKE)
        // Grosimea inelelor crește cu mărimea zonei: la fel pe un telefon de 5" și pe o tabletă de 12".
        var side: Float = Math.max(1f, Math.min(w, h))
        var thin: Float = Math.max(4f, side * 0.004f)
        var wide: Float = Math.max(14f, side * 0.013f)
        var count: Int = 8
        for (i in 0 until count) {
            var level: Float = levelAt(i * 5, 40)
            var radius: Float = Math.min(w, h) * (0.06f + (i).toFloat() * 0.055f) + level * h * 0.06f
            paint.setStrokeWidth(thin + level * wide)
            paint.setAlpha(70 + ((level * (185).toFloat())).toInt())
            canvas.drawCircle(cx, cy, radius, paint)
        }
        paint.setAlpha(255)
        paint.setStyle(Paint.Style.FILL)
    }
}
