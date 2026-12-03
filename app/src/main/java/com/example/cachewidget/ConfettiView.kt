package com.example.cachewidget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * ГИБРИДНАЯ версия: сначала 2 секунды показывает красный контрольный круг
 * (он доказанно рисуется), затем запускает салют. Каждый этап пишет
 * строку в журнал — по журналу видно, где именно всё останавливается.
 */
class ConfettiView(context: Context) : View(context) {

    private class Particle {
        var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
        var color = 0; var radius = 0f
    }

    private val particles = mutableListOf<Particle>()
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFF0000.toInt()
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var started = false
    private var showControlCircle = true
    private var anim: ValueAnimator? = null
    private var lastFraction = 0f
    private var tickLogged = false

    fun burst() {
        post {
            if (started) return@post
            started = true
            (context as? Activity)?.let {
                Logger.log(it, Logger.Level.INFO,
                    "КОНФЕТТИ: старт, размер вида ${width}x${height}")
            }
            invalidate()
            // Этап 1: красный круг 2 секунды
            postDelayed({
                showControlCircle = false
                startConfetti()
            }, 2000)
        }
    }

    private fun startConfetti() {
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
        invalidate()

        lastFraction = 0f
        anim?.cancel()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 4000
        a.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            override fun onAnimationUpdate(animation: ValueAnimator) {
                val fraction = animation.animatedValue as Float
                val dt = (fraction - lastFraction) * (a.duration / 1000f)
                lastFraction = fraction
                if (!tickLogged) {
                    tickLogged = true
                    (context as? Activity)?.let {
                        Logger.log(it, Logger.Level.INFO, "КОНФЕТТИ: анимация тикает")
                    }
                }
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
        if (showControlCircle) {
            canvas.drawCircle(width / 2f, height / 2f, width * 0.25f, circlePaint)
            return
        }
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
