package app.halovyn.visualizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class WaveView : View {
    constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
        paint.setStyle(Paint.Style.FILL)
    }
    var mode: Int = 0
    var detail = 1
    var color = 0xFFD6D8E0.toInt()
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
            breathT = (((System.nanoTime() % 2000000000L)).toFloat() / 1000000000f).toFloat()
        }
        paint.setColor(0xFF050506.toInt())
        paint.setAlpha(255)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.setColor(color)
        if (mode == 1) {
            drawCircle(canvas, w, h)
        } else if (mode == 2) {
    drawRings(canvas, w, h)
} else {
    drawBars(canvas, w, h)
}
        drawHint(canvas, w, h)
    }
    private fun drawHint(canvas: Canvas, w: Float, h: Float) {
        if (hint == null || hint.isEmpty()) {
            return
        }
        paint.setStyle(Paint.Style.FILL)
        paint.setTextAlign(Paint.Align.CENTER)
        paint.setTextSize(Math.max(28f, h * 0.07f))
        var max: Float = w - 48f
        var lines: java.util.ArrayList<String> = wrapHint(max)
        while (lines.size > 4 && paint.getTextSize() > 22f) {
            paint.setTextSize(paint.getTextSize() - 2f)
            lines = wrapHint(max)
        }
        var lineH: Float = paint.getTextSize() * 1.25f
        var top: Float = h * 0.5f - lineH * (lines.size).toFloat() * 0.5f
        var widest: Float = 0f
        for (i in 0 until lines.size) {
            widest = Math.max(widest, (paint.measureText(lines.get(i))).toFloat())
        }
        paint.setColor(0xCC050506.toInt())
        rect.set(w * 0.5f - widest * 0.5f - 16f, top - 10f, w * 0.5f + widest * 0.5f + 16f, top + lineH * (lines.size).toFloat() + 8f)
        canvas.drawRoundRect(rect, 12f, 12f, paint)
        paint.setColor(color)
        paint.setAlpha(230)
        var y: Float = top + paint.getTextSize()
        for (i in 0 until lines.size) {
            canvas.drawText(lines.get(i), w * 0.5f, y, paint)
            y += lineH
        }
        paint.setTextAlign(Paint.Align.LEFT)
        paint.setAlpha(255)
    }
    private fun wrapHint(max: Float): java.util.ArrayList<String> {
        var lines: java.util.ArrayList<String> = java.util.ArrayList()
        var words: Array<String> = (hint.split(" ".toRegex())).toTypedArray()
        var line: StringBuilder = StringBuilder()
        for (i in 0 until words.size) {
            var next: String? = if (line.length == 0) words[i] else line.toString() + " " + words[i]
            if (line.length > 0 && paint.measureText(next) > max) {
                lines.add(line.toString())
                line = StringBuilder(words[i])
            } else {
                line = StringBuilder(next)
            }
        }
        if (line.length > 0) {
            lines.add(line.toString())
        }
        return lines
    }
    private fun levelAt(index: Int, count: Int): Float {
        var level: Float = bands[Math.min(bands.size - 1, index * bands.size / count)]
        if (!playing) {
            return level
        }
        if (still && level <= 0.12f) {
            return level
        }
        var breath: Float = (if (calm) 0.04f else 0.16f) + 0.1f * (Math.sin((breathT).toDouble() * 5.2 + (index).toDouble() * 0.55)).toFloat()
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
        var stroke: Float = Math.max(3f, Math.min(8f, w * 0.006f))
        circlePath.rewind()
        circlePath.addCircle(cx, cy, radius, Path.Direction.CW)
        var count: Int = 32
        for (i in 0 until count) {
            var angle: Double = (-Math.PI / 2 + i * Math.PI * 2 / count).toDouble()
            var level: Float = levelAt(i, count)
            var inner: Float = radius + 6f
            var outer: Float = inner + 12f + level * Math.min(w, h) * 0.22f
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
        var count: Int = 8
        for (i in 0 until count) {
            var level: Float = levelAt(i * 5, 40)
            var radius: Float = Math.min(w, h) * (0.06f + (i).toFloat() * 0.055f) + level * h * 0.06f
            paint.setStrokeWidth(4f + level * 14f)
            paint.setAlpha(70 + ((level * (185).toFloat())).toInt())
            canvas.drawCircle(cx, cy, radius, paint)
        }
        paint.setAlpha(255)
        paint.setStyle(Paint.Style.FILL)
    }
}
