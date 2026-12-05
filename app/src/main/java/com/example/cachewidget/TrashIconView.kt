package com.example.cachewidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Корзина в кольце «Кэш». На время очистки крышка откидывается,
 * внутри растёт уровень собранного «мусора», в конце крышка
 * закрывается, и корзина остаётся пустой — кэш-то очищен.
 */
class TrashIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var mainColor = Color.WHITE
    private var fillColor = 0xFF4CAF50.toInt()

    // Крышка: 0 — закрыта, 1 — открыта
    private var lidOpen = 0f

    // Наполнение корзины: 0 — пустая, 1 — полная
    private var fill = 0f

    private var lidAnimator: ValueAnimator? = null
    private var fillAnimator: ValueAnimator? = null

    fun setColors(main: Int, fill: Int) {
        mainColor = main
        fillColor = fill
        invalidate()
    }

    /** Уровень наполнения 0..1 — по ходу очистки. */
    fun setFill(level: Float) {
        fill = level.coerceIn(0f, 1f)
        invalidate()
    }

    fun openLid() {
        lidAnimator?.cancel()
        lidAnimator = ValueAnimator.ofFloat(lidOpen, 1f).apply {
            duration = 450
            addUpdateListener {
                lidOpen = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Конец очистки: крышка закрывается, корзина опустошается. */
    fun closeAndEmpty() {
        lidAnimator?.cancel()
        lidAnimator = ValueAnimator.ofFloat(lidOpen, 0f).apply {
            duration = 350
            addUpdateListener {
                lidOpen = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        fillAnimator?.cancel()
        fillAnimator = ValueAnimator.ofFloat(fill, 0f).apply {
            duration = 600
            addUpdateListener {
                fill = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun reset() {
        lidAnimator?.cancel()
        fillAnimator?.cancel()
        lidOpen = 0f
        fill = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val side = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f

        // Корзина шире прежней: 0.68 стороны вместо 0.56
        val bodyW = side * 0.68f
        val bodyH = side * 0.46f
        val bodyTop = cy - bodyH * 0.18f
        val bodyBottom = cy + bodyH * 0.62f
        val botW = bodyW * 0.84f

        val body = Path().apply {
            moveTo(cx - bodyW / 2f, bodyTop)
            lineTo(cx + bodyW / 2f, bodyTop)
            lineTo(cx + botW / 2f, bodyBottom)
            lineTo(cx - botW / 2f, bodyBottom)
            close()
        }

        // «Мусор» внутри: растёт снизу во время очистки
        if (fill > 0f) {
            val fillH = (bodyBottom - bodyTop) * fill * 0.9f
            canvas.save()
            canvas.clipPath(body)
            paint.style = Paint.Style.FILL
            paint.color = fillColor
            canvas.drawRect(
                cx - bodyW / 2f, bodyBottom - fillH, cx + bodyW / 2f, bodyBottom, paint
            )
            canvas.restore()
        }

        // Корпус с рёбрами — как в иконке из разметки
        paint.color = mainColor
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = side * 0.07f
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(body, paint)

        val ribTop = bodyTop + (bodyBottom - bodyTop) * 0.2f
        val ribBottom = bodyBottom - (bodyBottom - bodyTop) * 0.1f
        paint.strokeWidth = side * 0.05f
        canvas.drawLine(cx - bodyW * 0.16f, ribTop, cx - botW * 0.15f, ribBottom, paint)
        canvas.drawLine(cx + bodyW * 0.16f, ribTop, cx + botW * 0.15f, ribBottom, paint)

        // Крышка: вращается вокруг левого края, открывается назад
        val lidW = bodyW * 1.25f
        val lidH = side * 0.08f
        canvas.save()
        canvas.translate(cx - lidW / 2f, bodyTop)
        canvas.rotate(-lidOpen * 75f)
        paint.style = Paint.Style.FILL
        paint.color = mainColor
        canvas.drawRoundRect(RectF(0f, -lidH, lidW, 0f), lidH / 2f, lidH / 2f, paint)
        // Ручка
        val handleW = lidW * 0.24f
        canvas.drawRoundRect(
            RectF(lidW / 2f - handleW / 2f, -lidH * 2.1f, lidW / 2f + handleW / 2f, -lidH),
            lidH / 3f, lidH / 3f, paint
        )
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        lidAnimator?.cancel()
        fillAnimator?.cancel()
        super.onDetachedFromWindow()
    }
}
