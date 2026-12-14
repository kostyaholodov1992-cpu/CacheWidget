package com.example.cachewidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

/**
 * Новогодняя кнопка «Очистить»: ночное небо, силуэт гор со снежными шапками,
 * постоянный снег и сани Деда Мороза с оленями, которые едут по низу.
 * Горы занимают только верхнюю часть — текст всегда читается.
 * Сани делают один проезд за экран, затем начинается следующий — без наложений.
 */
class NewYearClearButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        // Длительность одного проезда саней через кнопку
        const val RIDE_MS = 6500L
        const val LABEL = "Очистить"
    }

    private val dp = resources.displayMetrics.density

    // --- Краски ---

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 17f * dp
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val mountainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#152B58")
    }

    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F4F8FF")
    }

    private val fieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5CFFFFFF")
    }

    private val flakePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F2FFFFFF")
    }

    private val sleighBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C62828")
    }

    private val sleighRunner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F6C445")
        style = Paint.Style.STROKE
        strokeWidth = 2f * dp
        strokeCap = Paint.Cap.ROUND
    }

    private val deerBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7A4E28")
    }

    private val deerDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5C3A1E")
    }

    private val antlerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3E2712")
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * dp
        strokeCap = Paint.Cap.ROUND
    }

    private val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E53935")
    }

    private val skinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F6CFA0")
    }

    private val beardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFFFF")
    }

    private val sackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8E2B23")
    }

    // --- Снежинки ---

    private class Flake(
        var baseX: Float,
        var y: Float,
        val r: Float,
        val speed: Float,
        val amp: Float,
        val period: Float,
        val phase: Float
    )

    private val flakes = mutableListOf<Flake>()

    private var lastFrame = 0L
    private var startedAt = 0L
    private var animator: ValueAnimator? = null
    private val clipPath = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        skyPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            Color.parseColor("#0F2B5E"),
            Color.parseColor("#3E6FC8"),
            Shader.TileMode.CLAMP
        )
        flakes.clear()
        val count = (w / (9f * dp)).toInt().coerceIn(28, 130)
        repeat(count) {
            flakes.add(
                Flake(
                    baseX = (Math.random() * w).toFloat(),
                    y = (Math.random() * h).toFloat(),
                    r = (0.9f + Math.random().toFloat() * 1.8f) * dp,
                    speed = 0.05f + Math.random().toFloat() * 0.07f,
                    amp = (2f + Math.random().toFloat() * 5f) * dp,
                    period = 900f + Math.random().toFloat() * 900f,
                    phase = (Math.random() * Math.PI * 2).toFloat()
                )
            )
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrame = SystemClock.uptimeMillis()
        startedAt = lastFrame
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                lastFrame = SystemClock.uptimeMillis()
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now

        // Округлые углы — как у Material-кнопки
        clipPath.reset()
        clipPath.addRoundRect(RectF(0f, 0f, w, h), 12f * dp, 12f * dp, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // Небо
        canvas.drawRect(0f, 0f, w, h, skyPaint)

        // Горы с шапками — фиксированные
        drawMountains(canvas, w, h)

        // Снежное поле внизу
        canvas.drawRect(0f, h * 0.76f, w, h, fieldPaint)

        // Сани: один проезд, затем следующий
        drawSleighGroup(canvas, w, h, now)

        // Снег поверх всего, текст — поверх снега
        updateAndDrawSnow(canvas, w, h, dt, now)
        canvas.drawText(LABEL, w / 2f, h * 0.56f + textPaint.textSize * 0.35f, textPaint)

        canvas.restore()
    }

    // Горы: тёмный силуэт хребта со снежными шапками на вершинах
    private fun drawMountains(canvas: Canvas, w: Float, h: Float) {
        val baseY = h * 0.46f
        val maxH = h * 0.34f
        val xs = floatArrayOf(0f, 0.13f, 0.27f, 0.40f, 0.55f, 0.68f, 0.82f, 0.93f, 1f)
        val fr = floatArrayOf(0.75f, 0.15f, 0.65f, 0.08f, 0.60f, 0.20f, 0.68f, 0.28f, 0.8f)
        val ys = FloatArray(xs.size) { baseY - (1f - fr[it]) * maxH }

        val path = Path()
        path.moveTo(-w * 0.02f, baseY)
        for (i in xs.indices) path.lineTo(xs[i] * w, ys[i])
        path.lineTo(w * 1.02f, baseY)
        path.close()
        canvas.drawPath(path, mountainPaint)

        // Шапки на вершинах (локальные максимумы хребта)
        val peaks = listOf(1, 3, 5, 7)
        for (p in peaks) {
            val vx = xs[p] * w
            val vy = ys[p]
            val px = xs[p - 1] * w; val py = ys[p - 1]
            val nx = xs[p + 1] * w; val ny = ys[p + 1]
            val ax = vx + (px - vx) * 0.32f
            val ay = vy + (py - vy) * 0.32f
            val bx = vx + (nx - vx) * 0.32f
            val by = vy + (ny - vy) * 0.32f
            val zig = 2.2f * dp
            val cap = Path()
            cap.moveTo(vx, vy)
            cap.lineTo(ax, ay)
            cap.lineTo(ax + (bx - ax) * 0.25f, ay + (by - ay) * 0.25f + zig)
            cap.lineTo(ax + (bx - ax) * 0.5f, ay + (by - ay) * 0.5f)
            cap.lineTo(ax + (bx - ax) * 0.75f, ay + (by - ay) * 0.75f + zig)
            cap.lineTo(bx, by)
            cap.close()
            canvas.drawPath(cap, capPaint)
        }
    }

    // Сани: мешок → сани с Сантой → два оленя. Движение слева направо
    private fun drawSleighGroup(canvas: Canvas, w: Float, h: Float, now: Long) {
        val ride = ((now - startedAt) % RIDE_MS) / RIDE_MS.toFloat()
        val groupW = 175f * dp
        val headX = -90f * dp + ride * (w + groupW)
        val bob = (sin(now / 170.0) * 1.3f * dp).toFloat()
        val gy = h * 0.86f + bob

        drawSack(canvas, headX - 74f * dp, gy)
        drawSleigh(canvas, headX - 52f * dp, gy)
        drawDeer(canvas, headX - 29f * dp, gy, now, 1)
        drawDeer(canvas, headX, gy, now, 2)
    }

    private fun drawDeer(canvas: Canvas, cx: Float, gy: Float, now: Long, phase: Int) {
        val t = (now + phase * 97L) / 1000.0
        // Ноги с лёгким «бегом»
        val offs = floatArrayOf(-6f, -2.5f, 2.5f, 6f)
        for (i in offs.indices) {
            val swing = (sin(t * 9 + i * 1.6) * 1.8f * dp).toFloat()
            canvas.drawLine(cx + offs[i] * dp, gy - 6f * dp, cx + offs[i] * dp + swing, gy, deerDark)
        }
        // Хвост
        canvas.drawCircle(cx - 9f * dp, gy - 10f * dp, 1.6f * dp, deerDark)
        // Тело
        canvas.drawOval(RectF(cx - 9f * dp, gy - 14f * dp, cx + 9f * dp, gy - 4f * dp), deerBody)
        // Шея и голова
        canvas.drawLine(cx + 5f * dp, gy - 12f * dp, cx + 8.5f * dp, gy - 16f * dp, deerBody)
        canvas.drawOval(RectF(cx + 5.5f * dp, gy - 19f * dp, cx + 11.5f * dp, gy - 13f * dp), deerBody)
        // Рога
        canvas.drawLine(cx + 8f * dp, gy - 19f * dp, cx + 6.5f * dp, gy - 23f * dp, antlerPaint)
        canvas.drawLine(cx + 6.5f * dp, gy - 23f * dp, cx + 5f * dp, gy - 24.5f * dp, antlerPaint)
        canvas.drawLine(cx + 6.5f * dp, gy - 23f * dp, cx + 7.5f * dp, gy - 25f * dp, antlerPaint)
        // Красный нос — как у Рудольфа
        canvas.drawCircle(cx + 11.5f * dp, gy - 14.5f * dp, 1.4f * dp, nosePaint)
    }

    private fun drawSleigh(canvas: Canvas, sx: Float, gy: Float) {
        // Полоз
        val runner = Path()
        runner.moveTo(sx - 17f * dp, gy)
        runner.quadTo(sx - 16f * dp, gy - 6f * dp, sx - 10f * dp, gy - 6f * dp)
        runner.lineTo(sx + 6f * dp, gy - 6f * dp)
        runner.quadTo(sx + 12f * dp, gy - 6f * dp, sx + 13f * dp, gy)
        canvas.drawPath(runner, sleighRunner)
        // Корпус саней
        canvas.drawRoundRect(RectF(sx - 15f * dp, gy - 16f * dp, sx + 8f * dp, gy - 7f * dp), 4f * dp, 4f * dp, sleighBody)
        // Санта: тело, голова, шапка с помпоном, борода
        canvas.drawCircle(sx - 4f * dp, gy - 19f * dp, 4.2f * dp, sleighBody)
        canvas.drawCircle(sx - 4f * dp, gy - 25f * dp, 3.2f * dp, skinPaint)
        canvas.drawCircle(sx - 4f * dp, gy - 26.5f * dp, 2.6f * dp, sleighBody)
        canvas.drawCircle(sx - 4f * dp, gy - 28.5f * dp, 1.1f * dp, beardPaint)
        canvas.drawCircle(sx - 5.5f * dp, gy - 23.5f * dp, 1.4f * dp, beardPaint)
    }

    private fun drawSack(canvas: Canvas, cx: Float, gy: Float) {
        canvas.drawOval(RectF(cx - 7f * dp, gy - 12f * dp, cx + 7f * dp, gy + 1f * dp), sackPaint)
        canvas.drawCircle(cx, gy - 12f * dp, 2.2f * dp, sackPaint)
    }

    // Снег: снежинки падают постоянно, слегка покачиваясь
    private fun updateAndDrawSnow(canvas: Canvas, w: Float, h: Float, dt: Float, now: Long) {
        for (f in flakes) {
            f.y += f.speed * dt * h * 3.2f
            if (f.y > h + f.r) {
                f.y = -f.r
                f.baseX = (Math.random() * w).toFloat()
            }
            val x = f.baseX + sin(now / f.period * (2.0 * Math.PI).toFloat() + f.phase) * f.amp
            canvas.drawCircle(x, f.y, f.r, flakePaint)
        }
    }
}
