package com.example.cachewidget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Полноэкранный слой конфетти. Стартует строго после первой раскладки,
 * когда известны настоящие размеры экрана, — иначе физика считалась бы
 * от нулевых границ вида и салют получался бы невидимым.
 */
class ConfettiView(context: Context) : View(context) {

    private class Particle {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var color = 0
        var radius = 0f
    }

    private val particles = mutableListOf<Particle>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private var anim: ValueAnimator? = null
    private var lastFraction = 0f

    /** Запускает салют, дождавшись настоящих размеров вида. */
    fun burst() {
        if (width > 0 && height > 0) {
            startInternal()
            return
        }
        // Вид ещё не разложен: ждём первую раскладку и только тогда стреляем
        addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View?, l: Int, t: Int, r: Int, b: Int,
                ol: Int, ot: Int, orr: Int, ob: Int
            ) {
                removeOnLayoutChangeListener(this)
                startInternal()
            }
        })
    }

    private fun startInternal() {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)

        val cx = w / 2f
        val cy = h * 0.4f

        val colors = intArrayOf(
            0xFFF44336.toInt(), 0xFFFFB300.toInt(), 0xFF4CAF50.toInt(),
            0xFF2196F3.toInt(), 0xFF9C27B0.toInt(), 0xFFFFEB3B.toInt()
        )

        particles.clear()
        repeat(60) {
            val p = Particle()
            val angle = (-Math.PI / 2.0) + (Random.nextDouble() - 0.5) * Math.PI * 1.4
            val speed = w * (0.08f + Random.nextFloat() * 0.15f)
            p.x = cx
            p.y = cy
            p.vx = (cos(angle) * speed).toFloat()
            p.vy = (sin(angle) * speed).toFloat()
            p.color = colors[Random.nextInt(colors.size)]
            p.radius = w * (0.015f + Random.nextFloat() * 0.015f)
            particles.add(p)
        }

        lastFraction = 0f
        anim?.cancel()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 4000
        a.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            override fun onAnimationUpdate(animation: ValueAnimator) {
                val fraction = animation.animatedValue as Float
                val dt = (fraction - lastFraction) * (a.duration / 1000f)
                lastFraction = fraction

                for (p in particles) {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.vy += h * 0.15f * dt
                    p.vx *= 0.99f
                    p.vy *= 0.995f
                }
                alpha = if (fraction > 0.8f) ((1f - fraction) / 0.2f) else 1f
                invalidate()
            }
        })
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                (parent as? ViewGroup)?.removeView(this@ConfettiView)
            }
        })
        anim = a
        a.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (p in particles) {
            paint.color = p.color
            canvas.drawCircle(p.x, p.y, p.radius, paint)
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }
}
