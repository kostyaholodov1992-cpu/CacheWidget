package com.example.cachewidget

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.min
import kotlin.random.Random

/**
 * Круговой индикатор: «баранка» с дорожкой и анимированным заполнением.
 * Умеет менять тон и запускать конфетти.
 */
class ProgressRing @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFF5368FE.toInt()
    }
    private val confettiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val animator = ValueAnimator()

    // 0..100
    var progressValue = 0f
        private set

    // Частицы конфетти: позиция, скорость, цвет, радиус
    private class Particle {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var color = 0
        var radius = 0f
    }

    private val particles = mutableListOf<Particle>()
    private var confettiAnim: ValueAnimator? = null

    init {
        // Дорожка подстраивается под тему: на тёмном — светлая, на светлом — тёмная
        val dark = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        trackPaint.color = if (dark) 0x30FFFFFF.toInt() else 0x20000000

        animator.duration = 700
        animator.interpolator = DecelerateInterpolator()
        animator.addUpdateListener {
            progressValue = it.animatedValue as Float
            invalidate()
        }
    }

    /** Меняет цвет заливки кольца (тон: спокойный, тёплый, горячий). */
    fun setToneColor(color: Int) {
        fillPaint.color = color
        invalidate()
    }

    fun setProgressAnimated(value: Int, color: Int? = null) {
        color?.let { fillPaint.color = it }
        animator.cancel()
        animator.setFloatValues(progressValue, value.toFloat())
        animator.start()
    }

    /**
     * «Выдох»: кольцо мягко сжимается и возвращается с лёгким перелётом.
     * Используется как отклик на завершённую очистку — как будто облегчённо выдохнул.
     */
    fun breathe() {
        val breatheX = ObjectAnimator.ofFloat(this, View.SCALE_X, 1f, 0.9f, 1.05f, 1f)
        val breatheY = ObjectAnimator.ofFloat(this, View.SCALE_Y, 1f, 0.9f, 1.05f, 1f)
        breatheX.duration = 700
        breatheY.duration = 700
        breatheX.interpolator = DecelerateInterpolator()
        breatheY.interpolator = DecelerateInterpolator()
        breatheX.start()
        breatheY.start()
    }

    /** Салют из центра кольца. */
    fun confetti() {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val colors = intArrayOf(
            0xFFF44336.toInt(), 0xFFFFB300.toInt(), 0xFF4CAF50.toInt(),
            0xFF2196F3.toInt(), 0xFF9C27B0.toInt()
        )

        particles.clear()
        repeat(24) {
            val p = Particle()
            p.x = w / 2f
            p.y = h / 2f
            p.vx = (Random.nextFloat() - 0.5f) * w * 1.6f
            p.vy = -(Random.nextFloat() * h * 1.2f + h * 0.4f)
            p.color = colors[Random.nextInt(colors.size)]
            p.radius = min(w, h) * (0.05f + Random.nextFloat() * 0.04f)
            particles.add(p)
        }

        confettiAnim?.cancel()
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 1200
        anim.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            override fun onAnimationUpdate(animation: ValueAnimator) {
                // Гравитация тянет частицы вниз
                for (p in particles) {
                    p.x += p.vx * 0.016f
                    p.y += p.vy * 0.016f
                    p.vy += h * 0.06f
                }
                invalidate()
            }
        })
        confettiAnim = anim
        anim.start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val stroke = min(w, h) / 10f
        trackPaint.strokeWidth = stroke
        fillPaint.strokeWidth = stroke
        val inset = stroke / 2f + 2
        rect.set(inset, inset, w - inset, h - inset)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (progressValue > 0f) {
            canvas.drawArc(rect, -90f, 360f * progressValue / 100f, false, fillPaint)
        }
        for (p in particles) {
            confettiPaint.color = p.color
            canvas.drawCircle(p.x, p.y, p.radius, confettiPaint)
        }
    }
}

