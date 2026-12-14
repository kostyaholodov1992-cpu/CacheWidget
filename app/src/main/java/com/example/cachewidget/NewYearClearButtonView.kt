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
 * Новогодняя кнопка «Очистить»: ночное небо, горы со снежными шапками,
 * падающий снег и белая силуэтная упряжка по мотивам классического силуэта —
 * три оленя в прыжке с ветвистыми рогами, сани с Саной и вожжи дугами.
 * Упряжка делает один проезд, затем начинается следующий.
 */
class NewYearClearButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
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
        color = Color.parseColor("#40FFFFFF")
    }

    private val flakePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F2FFFFFF")
    }

    // Единый белый силуэт для оленей, саней и Санты
    private val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
    }

    private val whiteStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * dp
        strokeCap = Paint.Cap.ROUND
    }

    private val reinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * dp
        strokeCap = Paint.Cap.ROUND
    }

    // --- Снежинки ---

    private class Flake(
        var baseX: Float,
        var y: Float,
        val r: Float,
        val vy: Float,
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
                    vy = (80f + Math.random().toFloat() * 100f) * dp,
                    amp = (2f + Math.random().toFloat() * 5f) * dp,
                    period = 900f + Math.random().toFloat() * 900f,
                    phase = Math.random().toFloat() * 2f * Math.PI.toFloat()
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
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.05f)

        clipPath.reset()
        clipPath.addRoundRect(RectF(0f, 0f, w, h), 12f * dp, 12f * dp, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        canvas.drawRect(0f, 0f, w, h, skyPaint)
        drawMountains(canvas, w, h)
        canvas.drawRect(0f, h * 0.76f, w, h, fieldPaint)

        drawSleighGroup(canvas, w, h, now)

        drawSnow(canvas, w, h, dt, now)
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

    // Упряжка: сани с Сантой позади, впереди три оленя в прыжке,
    // вожжи тянутся дугами от руки Санты к мордам оленей
    private fun drawSleighGroup(canvas: Canvas, w: Float, h: Float, now: Long) {
        val ride = ((now - startedAt) % RIDE_MS) / RIDE_MS.toFloat()
        val groupW = 177f * dp
        val headX = -167f * dp + ride * (w + groupW)
        val t = now / 1000f

        val d3 = headX - 21f * dp   // передний олень
        val d2 = d3 - 42f * dp
        val d1 = d2 - 42f * dp
        val sleighX = d1 - 55f * dp
        val gy = h * 0.86f + sin(t * 3f) * 1.2f * dp

        drawReins(canvas, sleighX, gy, d1, d2, d3, t)
        drawSleigh(canvas, sleighX, gy)
        drawDeer(canvas, d1, gy, t, 0f)
        drawDeer(canvas, d2, gy, t, 2.1f)
        drawDeer(canvas, d3, gy, t, 4.2f)
    }

    // Вожжи: от руки Санты к мордам оленей, двумя провисающими дугами
    private fun drawReins(
        canvas: Canvas,
        sleighX: Float,
        gy: Float,
        d1: Float,
        d2: Float,
        d3: Float,
        t: Float
    ) {
        val pts = listOf(
            sleighX + 1.5f * dp to gy - 26f * dp,
            d1 + 20.5f * dp to gy - 22f * dp,
            d2 + 20.5f * dp to gy - 22f * dp,
            d3 + 20.5f * dp to gy - 22f * dp
        )
        for (i in 0 until pts.size - 1) {
            val (ax, ay) = pts[i]
            val (bx, by) = pts[i + 1]
            val mx = (ax + bx) / 2f
            val my = maxOf(ay, by)
            val sag1 = (6f + sin(t * 2f + i) * 0.6f) * dp
            val sag2 = (10f + sin(t * 2f + i + 0.8f) * 0.6f) * dp
            val c1 = Path()
            c1.moveTo(ax, ay)
            c1.quadTo(mx, my + sag1, bx, by)
            canvas.drawPath(c1, reinPaint)
            val c2 = Path()
            c2.moveTo(ax, ay)
            c2.quadTo(mx, my + sag2, bx, by)
            canvas.drawPath(c2, reinPaint)
        }
    }

    // Олень-силуэт в прыжке: тело выгнуто, передние ноги вытянуты вперёд,
    // задние назад, шея вперёд-вверх, ветвистые рога. У каждого свой такт
    private fun drawDeer(canvas: Canvas, cx: Float, gy: Float, t: Float, phase: Float) {
        val bob = sin(t * 3f + phase) * 1.2f * dp
        val p = cx
        val g = gy + bob

        // Задние ноги — простёрты назад, как в галопе
        val hl = Path()
        hl.moveTo(p - 9f * dp, g - 11f * dp)
        hl.cubicTo(p - 13f * dp, g - 9f * dp, p - 16f * dp, g - 7f * dp, p - 19f * dp, g - 2.5f * dp)
        canvas.drawPath(hl, whiteStroke)
        val hl2 = Path()
        hl2.moveTo(p - 7f * dp, g - 10.5f * dp)
        hl2.cubicTo(p - 11f * dp, g - 8.5f * dp, p - 13f * dp, g - 7f * dp, p - 15.5f * dp, g - 3.5f * dp)
        canvas.drawPath(hl2, whiteStroke)

        // Передние ноги — вытянуты вперёд-вниз, лёгкое движение в такт
        val swing = sin(t * 9f + phase) * 1.6f * dp
        val fl = Path()
        fl.moveTo(p + 7f * dp, g - 12f * dp)
        fl.cubicTo(p + 11f * dp, g - 9f * dp, p + 13f * dp, g - 6f * dp, p + 14.5f * dp + swing, g - 1.5f * dp)
        canvas.drawPath(fl, whiteStroke)
        val fl2 = Path()
        fl2.moveTo(p + 5f * dp, g - 11f * dp)
        fl2.cubicTo(p + 8.5f * dp, g - 9f * dp, p + 10f * dp, g - 6.5f * dp, p + 10.5f * dp + swing * 0.7f, g - 3.5f * dp)
        canvas.drawPath(fl2, whiteStroke)

        // Хвост
        canvas.drawLine(p - 12.5f * dp, g - 15f * dp, p - 15f * dp, g - 12f * dp, whiteStroke)

        // Тело: выгнутая спина, подтянутый живот
        val body = Path()
        body.moveTo(p + 13f * dp, g - 14f * dp)
        body.cubicTo(p + 14.5f * dp, g - 18f * dp, p + 10f * dp, g - 20.5f * dp, p + 4f * dp, g - 21.5f * dp)
        body.cubicTo(p - 2f * dp, g - 22.5f * dp, p - 9f * dp, g - 20.5f * dp, p - 12f * dp, g - 16.5f * dp)
        body.cubicTo(p - 14f * dp, g - 14f * dp, p - 14f * dp, g - 11.5f * dp, p - 11.5f * dp, g - 10.5f * dp)
        body.cubicTo(p - 5f * dp, g - 9f * dp, p + 5f * dp, g - 10f * dp, p + 9f * dp, g - 11f * dp)
        body.cubicTo(p + 12f * dp, g - 12f * dp, p + 12.5f * dp, g - 13f * dp, p + 13f * dp, g - 14f * dp)
        body.close()
        canvas.drawPath(body, whitePaint)

        // Шея: вытянута вперёд-вверх
        val neck = Path()
        neck.moveTo(p + 8f * dp, g - 12f * dp)
        neck.quadTo(p + 12f * dp, g - 14f * dp, p + 16f * dp, g - 21f * dp)
        neck.lineTo(p + 19f * dp, g - 19.5f * dp)
        neck.quadTo(p + 15f * dp, g - 13f * dp, p + 9f * dp, g - 10f * dp)
        neck.close()
        canvas.drawPath(neck, whitePaint)

        // Голова и морда
        canvas.drawOval(RectF(p + 13.5f * dp, g - 26f * dp, p + 20f * dp, g - 20.5f * dp), whitePaint)
        canvas.drawOval(RectF(p + 18f * dp, g - 24.5f * dp, p + 21.5f * dp, g - 21.5f * dp), whitePaint)

        // Ухо
        canvas.drawLine(p + 14f * dp, g - 25f * dp, p + 11.5f * dp, g - 27f * dp, whiteStroke)

        // Рога: две ветви назад-вверх с отростками
        val h1 = Path()
        h1.moveTo(p + 15f * dp, g - 25.5f * dp)
        h1.quadTo(p + 12f * dp, g - 29f * dp, p + 8f * dp, g - 31f * dp)
        h1.quadTo(p + 6f * dp, g - 32f * dp, p + 5.5f * dp, g - 34f * dp)
        canvas.drawPath(h1, whiteStroke)
        canvas.drawLine(p + 13f * dp, g - 27.5f * dp, p + 15f * dp, g - 30.5f * dp, whiteStroke)
        canvas.drawLine(p + 10f * dp, g - 30f * dp, p + 12f * dp, g - 32.5f * dp, whiteStroke)
        val h2 = Path()
        h2.moveTo(p + 17f * dp, g - 25.5f * dp)
        h2.quadTo(p + 18.5f * dp, g - 28.5f * dp, p + 16.5f * dp, g - 31.5f * dp)
        canvas.drawPath(h2, whiteStroke)
        canvas.drawLine(p + 18f * dp, g - 27.5f * dp, p + 20f * dp, g - 29f * dp, whiteStroke)
    }

    // Сани: глубокий корпус с высокой задней спинкой, передним завитком,
    // полоз с загнутым носом и опорами
    private fun drawSleigh(canvas: Canvas, sx: Float, gy: Float) {
        // Полоз
        val runner = Path()
        runner.moveTo(sx - 17f * dp, gy - 2f * dp)
        runner.lineTo(sx + 10f * dp, gy - 2f * dp)
        runner.quadTo(sx + 14.5f * dp, gy - 2f * dp, sx + 15f * dp, gy - 8f * dp)
        canvas.drawPath(runner, whiteStroke)

        // Опоры корпуса на полоз
        canvas.drawLine(sx - 11f * dp, gy - 7f * dp, sx - 11f * dp, gy - 2.5f * dp, whiteStroke)
        canvas.drawLine(sx + 6f * dp, gy - 7f * dp, sx + 6f * dp, gy - 2.5f * dp, whiteStroke)

        // Корпус: задняя спинка, наклонный борт, передний изгиб
        val body = Path()
        body.moveTo(sx - 15f * dp, gy - 4f * dp)
        body.lineTo(sx - 15f * dp, gy - 17f * dp)
        body.quadTo(sx - 14.5f * dp, gy - 20.5f * dp, sx - 11f * dp, gy - 20f * dp)
        body.lineTo(sx + 4f * dp, gy - 16.5f * dp)
        body.quadTo(sx + 9f * dp, gy - 16f * dp, sx + 10.5f * dp, gy - 12f * dp)
        body.quadTo(sx + 11.5f * dp, gy - 7f * dp, sx + 8f * dp, gy - 7f * dp)
        body.lineTo(sx + 8f * dp, gy - 4f * dp)
        body.close()
        canvas.drawPath(body, whitePaint)

        // Передний завиток
        val curl = Path()
        curl.moveTo(sx + 10.5f * dp, gy - 12f * dp)
        curl.quadTo(sx + 12.5f * dp, gy - 16f * dp, sx + 9.5f * dp, gy - 17.5f * dp)
        canvas.drawPath(curl, whiteStroke)

        // Санта: сидит в санях, рука с вожжами поднята вверх, колокольчик
        canvas.drawCircle(sx - 6f * dp, gy - 19f * dp, 4.8f * dp, whitePaint)   // туловище
        canvas.drawCircle(sx - 6.5f * dp, gy - 25f * dp, 2.9f * dp, whitePaint) // голова
        val hat = Path()
        hat.moveTo(sx - 9.5f * dp, gy - 26.5f * dp)
        hat.quadTo(sx - 7f * dp, gy - 30.5f * dp, sx - 3.5f * dp, gy - 29f * dp)
        canvas.drawPath(hat, whiteStroke)
        canvas.drawCircle(sx - 3f * dp, gy - 28.7f * dp, 1f * dp, whitePaint)   // помпон
        // Поднятая рука и колокольчик на ней
        canvas.drawLine(sx - 3.5f * dp, gy - 21.5f * dp, sx + 2f * dp, gy - 28f * dp, whiteStroke)
        canvas.drawCircle(sx + 2.2f * dp, gy - 29.5f * dp, 0.9f * dp, whitePaint)
    }

    // Снег: падает сверху вниз, слегка покачиваясь; у низа — наверх заново
    private fun drawSnow(canvas: Canvas, w: Float, h: Float, dt: Float, now: Long) {
        for (f in flakes) {
            f.y += f.vy * dt
            if (f.y > h + f.r) {
                f.y = -f.r
                f.baseX = (Math.random() * w).toFloat()
            }
            val x = f.baseX + sin(now / f.period * (2.0 * Math.PI).toFloat() + f.phase) * f.amp
            canvas.drawCircle(x, f.y, f.r, flakePaint)
        }
    }
}
