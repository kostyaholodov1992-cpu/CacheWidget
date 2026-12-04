package com.example.cachewidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Диск в кольце «Хранилище». Крутится по часовой стрелке четвертями:
 * четверть оборота — короткая остановка — следующая четверть.
 */
class DiskIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var mainColor = Color.WHITE
    private var accentColor = 0xFF4CAF50.toInt()

    private var angle = 0f
    private var animator: ValueAnimator? = null

    fun setColors(main: Int, accent: Int) {
        mainColor = main
        accentColor = accent
        invalidate()
    }

    /** Пошаговое вращение: четверть за секунду, между четвертями пауза. */
    fun startStepping() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 4000 // 4 четверти по 1 секунде, зациклено
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                val quarter = (t * 4).toInt()
                val frac = t * 4 - quarter
                // 60% секунды — поворот с плавным торможением, 40% — пауза
                angle = if (frac < 0.6f) {
                    val e = frac / 0.6f
                    quarter * 90f + 90f * (1f - (1f - e) * (1f - e))
                } else {
                    (quarter + 1) * 90f
                }
                invalidate()
            }
            start()
        }
    }

    fun stopStepping() {
        val a = animator ?: return
        animator = null
        // Плавно возвращаемся в исходное положение
        ValueAnimator.ofFloat(angle, 0f).apply {
            duration = 300
            addUpdateListener { v ->
                angle = v.animatedValue as Float
                invalidate()
            }
            start()
        }
        a.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val side = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val r = side * 0.34f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angle) // положительный угол — по часовой стрелке

        // Скруглённый квадрат — корпус диска
        paint.color = mainColor
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = side * 0.08f
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawRoundRect(RectF(-r, -r, r, r), r * 0.28f, r * 0.28f, paint)

        // Круг внутри — пластина
        paint.strokeWidth = side * 0.06f
        canvas.drawCircle(0f, 0f, r * 0.45f, paint)

        // Метка в правом нижнем углу — акцентным цветом
        paint.style = Paint.Style.FILL
        paint.color = accentColor
        canvas.drawCircle(r * 0.55f, r * 0.55f, side * 0.05f, paint)

        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
