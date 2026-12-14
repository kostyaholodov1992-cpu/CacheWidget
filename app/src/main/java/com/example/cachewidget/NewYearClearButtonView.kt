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
 * непрерывно падающий снег и белая силуэтная упряжка — три оленя, сани с Сантой
 * и мешок позади саней. Горы занимают только верхнюю часть — текст читается.
 * Упряжка делает один проезд за экран, затем начинается следующий.
 */
class NewYearClearButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        // Длительность одного проезда упряжки через кнопку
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

    // Снежное поле сделаем чуть прозрачнее, чтобы белый силуэт упряжки читался
    private val fieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#40FFFFFF")
    }

    private val flakePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F2FFFFFF")
    }

    // Единый белый силуэт для оленей, саней, Санты и мешка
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
        color = 0x88FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
        strokeCap = Paint.Cap.ROUND
    }

    // --- Снежинки ---

    private class Flake(
        var baseX: Float,
        var y: Float,
        val r: Float,
        val vy: Float,      // вертикальная скорость, пикселей в секунду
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
                    vy = (28f + Math.random().toFloat() * 42f) * dp,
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

        // Упряжка: один проезд, затем следующий
        drawSleighGroup(canvas, w, h, now)

        // Снег поверх всего, текст — поверх снега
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

    // Упряжка: мешок позади → сани с Сантой → три оленя впереди.
    // Движение слева направо, лёгкое покачивание на ходу
    private fun drawSleighGroup(canvas: Canvas, w: Float, h: Float, now: Long) {
        val ride = ((now - startedAt) % RIDE_MS) / RIDE_MS.toFloat()
        val groupW = 195f * dp
        val headX = -105f * dp + ride * (w + groupW)
        val bob = (sin(now / 170.0) * 1.3f * dp).toFloat()
        val gy = h * 0.88f + bob

        val sleighX = headX - 64f * dp
        val sackX = sleighX - 14f * dp

        drawSack(canvas, sackX, gy)
        drawSleigh(canvas, sleighX, gy)
        drawReins(canvas, sleighX, gy, headX)
        drawDeer(canvas, headX - 48f * dp, gy, now, 1)
        drawDeer(canvas, headX - 24f * dp, gy, now, 2)
        drawDeer(canvas, headX, gy, now, 3)
    }

    // Вожжи: от передка саней к первой паре оленей
    private fun drawReins(canvas: Canvas, sleighX: Float, gy: Float, headX: Float) {
        val startX = sleighX + 10f * dp
        val startY = gy - 18f * dp
        val endX = headX - 40f * dp
        val endY = gy - 21f * dp
        val midX = (startX + endX) / 2f
        val rein = Path()
        rein.moveTo(startX, startY)
        rein.quadTo(midX, gy - 16f * dp, endX, endY)
        canvas.drawPath(rein, reinPaint)
    }

    // Олень-силуэт: вытянутое тело, длинные тонкие ноги, изогнутая шея,
    // небольшая голова, ветвистые рога. Ноги перебирают, у каждого свой такт
    private fun drawDeer(canvas: Canvas, cx: Float, gy: Float, now: Long, phase: Int) {
        val t = (now + phase * 130L) / 1000.0

        // Ноги: две пары, тонкие, с бегущим шагом
        val legOffsets = floatArrayOf(-7f, -4.5f, 4.5f, 7f)
        for (i in legOffsets.indices) {
            val swing = (sin(t * 10 + i * 1.7) * 2.2f * dp).toFloat()
            canvas.drawLine(
                cx + legOffsets[i] * dp, gy - 13f * dp,
                cx + legOffsets[i] * dp + swing, gy - 0.5f * dp,
                whiteStroke
            )
        }

        // Хвост
        canvas.drawCircle(cx - 10.5f * dp, gy - 14.5f * dp, 1.1f * dp, whitePaint)

        // Тело: вытянутый овал
        canvas.drawOval(RectF(cx - 10.5f * dp, gy - 16.5f * dp, cx + 10.5f * dp, gy - 7f * dp), whitePaint)

        // Шея: изгиб вверх-вперёд
        val neck = Path()
        neck.moveTo(cx + 6.5f * dp, gy - 14f * dp)
        neck.quadTo(cx + 9.5f * dp, gy - 20f * dp, cx + 11.5f * dp, gy - 22f * dp)
        canvas.drawPath(neck, whiteStroke)

        // Голова и морда
        canvas.drawOval(RectF(cx + 9.5f * dp, gy - 24f * dp, cx + 15f * dp, gy - 19.5f * dp), whitePaint)

        // Рога: основная ветвь назад-вверх с отростками
        val horn = Path()
        horn.moveTo(cx + 11f * dp, gy - 23.5f * dp)
        horn.quadTo(cx + 10.5f * dp, gy - 27f * dp, cx + 7.5f * dp, gy - 29f * dp)
        canvas.drawPath(horn, whiteStroke)
        canvas.drawLine(cx + 10.6f * dp, gy - 26f * dp, cx + 8.8f * dp, gy - 26.8f * dp, whiteStroke)
        canvas.drawLine(cx + 10.2f * dp, gy - 28f * dp, cx + 8.8f * dp, gy - 28.4f * dp, whiteStroke)
        val horn2 = Path()
        horn2.moveTo(cx + 12f * dp, gy - 23.5f * dp)
        horn2.quadTo(cx + 12.5f * dp, gy - 27.5f * dp, cx + 14f * dp, gy - 29.5f * dp)
        canvas.drawPath(horn2, whiteStroke)
        canvas.drawLine(cx + 12.4f * dp, gy - 26.5f * dp, cx + 13.8f * dp, gy - 27f * dp, whiteStroke)
    }

    // Сани: изогнутый борт с завитком спереди, полоз с загнутым носом,
    // опоры от корпуса к полозу
    private fun drawSleigh(canvas: Canvas, sx: Float, gy: Float) {
        // Полоз
        val runner = Path()
        runner.moveTo(sx - 18f * dp, gy - 2f * dp)
        runner.lineTo(sx + 12f * dp, gy - 2f * dp)
        runner.quadTo(sx + 16.5f * dp, gy - 2f * dp, sx + 16.5f * dp, gy - 8f * dp)
        canvas.drawPath(runner, whiteStroke)

        // Опоры корпуса на полоз
        canvas.drawLine(sx - 12f * dp, gy - 8f * dp, sx - 12f * dp, gy - 2.5f * dp, whiteStroke)
        canvas.drawLine(sx + 7f * dp, gy - 8f * dp, sx + 7f * dp, gy - 2.5f * dp, whiteStroke)

        // Корпус: задняя спинка, дно, передний завиток
        val body = Path()
        body.moveTo(sx - 16f * dp, gy - 5f * dp)
        body.lineTo(sx - 16f * dp, gy - 13f * dp)
        body.quadTo(sx - 16f * dp, gy - 17f * dp, sx - 12f * dp, gy - 17f * dp)
        body.lineTo(sx + 5f * dp, gy - 17f * dp)
        body.lineTo(sx + 5f * dp, gy - 8f * dp)
        body.close()
        canvas.drawPath(body, whitePaint)

        // Передний завиток — классическая деталь саней
        val curl = Path()
        curl.moveTo(sx + 5f * dp, gy - 8f * dp)
        curl.quadTo(sx + 9f * dp, gy - 8f * dp, sx + 9.5f * dp, gy - 13f * dp)
        curl.quadTo(sx + 10f * dp, gy - 19f * dp, sx + 6f * dp, gy - 20f * dp)
        canvas.drawPath(curl, whiteStroke)

        // Санта: силуэт сидящего — спина, голова, колпак с помпоном
        canvas.drawCircle(sx - 3f * dp, gy - 21f * dp, 3.6f * dp, whitePaint)   // туловище
        canvas.drawCircle(sx - 3.5f * dp, gy - 26f * dp, 2.3f * dp, whitePaint) // голова
        val hat = Path()
        hat.moveTo(sx - 6f * dp, gy - 27.5f * dp)
        hat.quadTo(sx - 4f * dp, gy - 31f * dp, sx + 0.5f * dp, gy - 29.5f * dp)
        canvas.drawPath(hat, whiteStroke)
        canvas.drawCircle(sx + 1.2f * dp, gy - 29.3f * dp, 0.9f * dp, whitePaint) // помпон
    }

    // Мешок позади саней: округлый тюк с перетянутой горловиной
    private fun drawSack(canvas: Canvas, cx: Float, gy: Float) {
        canvas.drawOval(RectF(cx - 6.5f * dp, gy - 13f * dp, cx + 6.5f * dp, gy - 0.5f * dp), whitePaint)
        val neck = Path()
        neck.moveTo(cx - 2f * dp, gy - 12.5f * dp)
        neck.quadTo(cx, gy - 15.5f * dp, cx + 2f * dp, gy - 12.5f * dp)
        canvas.drawPath(neck, whitePaint)
    }

    // Снег: снежинки падают сверху вниз с постоянной скоростью,
    // слегка покачиваясь; достигнув низа — спавнятся сверху заново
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
