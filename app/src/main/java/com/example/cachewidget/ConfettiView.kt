package com.example.cachewidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Полноэкранный салют. Две «хлопушки» из нижних углов выстреливают
 * бумажные полоски и конфетти-кружочки: полоски кувыркаются (имитация 3D),
 * чуть покачиваются на падении и растворяются к концу.
 * Слой не перехватывает касания.
 */
class ConfettiView(context: Context) : View(context) {

    private class Particle(
        val x0: Float, val y0: Float,
        val vx: Float,          // горизонтальная скорость, px/сек
        val vy: Float,          // вертикальная скорость, px/сек
        val size: Float,
        val color: Int,
        val isCircle: Boolean,  // кружок или полоска
        val spin: Float,        // вращение полоски, град/сек
        val flipSpeed: Float,   // скорость «кувырка» (имитация 3D)
        val swayAmp: Float,     // размах покачивания при падении
        val swayFreq: Float,
        val delay: Float        // задержка старта, сек
    ) {
        var x = x0
        var y = y0
        var vyCur = vy
        var angle = Random.nextFloat() * 360f
        var flip = Random.nextFloat() * 6f
        var swayPhase = Random.nextFloat() * 6f
    }

    private val particles = mutableListOf<Particle>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var animator: ValueAnimator? = null
    private var lastElapsed = -1f

    // Сочная палитра: красный, оранжевый, жёлтый, зелёный, бирюза, синий, пурпур, розовый, янтарь
    private val palette = intArrayOf(
        0xFFF44336.toInt(), 0xFFFF9800.toInt(), 0xFFFFEB3B.toInt(),
        0xFF4CAF50.toInt(), 0xFF00BCD4.toInt(), 0xFF2196F3.toInt(),
        0xFF9C27B0.toInt(), 0xFFFF4081.toInt(), 0xFFFFC107.toInt()
    )

    private val durationMs = 3000L
    private val gravityK = 1.8f // сила гравитации в долях высоты экрана за сек²

    fun burst() {
        // Ждём, пока view получит размеры, — иначе высота будет нулевой
        post { startBurst() }
    }

    private fun startBurst() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return
        particles.clear()

        val rnd = Random
        val density = resources.displayMetrics.density

        // Хлопушка: пучок частиц из одной точки, летящий вверх и внутрь экрана
        fun cannon(count: Int, fromX: Float, toCenter: Boolean) {
            repeat(count) {
                val up = (0.55f + rnd.nextFloat() * 0.45f) * h        // вверх: 55–100% высоты в секунду
                val side = (0.20f + rnd.nextFloat() * 0.30f) * w      // в сторону: 20–50% ширины в секунду
                particles.add(
                    Particle(
                        x0 = fromX + (rnd.nextFloat() - 0.5f) * w * 0.06f,
                        y0 = h * (0.92f + rnd.nextFloat() * 0.08f),
                        vx = if (toCenter) side else -side,
                        vy = -up,
                        size = (4f + rnd.nextFloat() * 8f) * density,
                        color = palette[rnd.nextInt(palette.size)],
                        isCircle = rnd.nextInt(4) == 0,               // каждый четвёртый — кружочек
                        spin = (rnd.nextFloat() - 0.5f) * 720f,
                        flipSpeed = 3f + rnd.nextFloat() * 7f,
                        swayAmp = (8f + rnd.nextFloat() * 30f) * density,
                        swayFreq = 2f + rnd.nextFloat() * 4f,
                        delay = rnd.nextFloat() * 0.3f
                    )
                )
            }
        }

        cannon(80, w * 0.06f, toCenter = true)   // левый нижний угол
        cannon(80, w * 0.94f, toCenter = false)  // правый нижний угол

        lastElapsed = -1f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            addUpdateListener { anim ->
                val elapsed = (anim.animatedValue as Float) * durationMs / 1000f
                if (lastElapsed < 0f) lastElapsed = elapsed
                val dt = (elapsed - lastElapsed).coerceAtLeast(0f)
                lastElapsed = elapsed
                update(dt, elapsed, h)
                invalidate()
            }
            // Салют отыграл — снимаем слой с экрана
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    (parent as? ViewGroup)?.removeView(this@ConfettiView)
                }
            })
            start()
        }
    }

    private fun update(dt: Float, elapsed: Float, h: Float) {
        val g = h * gravityK
        val lifeEnd = durationMs / 1000f
        val fadeStart = lifeEnd * 0.7f

        for (p in particles) {
            val life = elapsed - p.delay
            if (life <= 0f) continue

            // Физика: гравитация тянет вниз, покачивание — вбок
            p.vyCur += g * dt
            p.x += p.vx * dt
            p.y += p.vyCur * dt
            p.x += sin(p.swayPhase + p.swayFreq * life) * p.swayAmp * dt
            p.angle += p.spin * dt
            p.flip += p.flipSpeed * dt
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val lifeEnd = durationMs / 1000f
        val fadeStart = lifeEnd * 0.7f
        // Последний кадр аниматора может прийти с elapsed = 0 при рестарте —
        // используем lastElapsed как «время жизни»
        val elapsed = lastElapsed

        for (p in particles) {
            val life = elapsed - p.delay
            if (life <= 0f) continue

            // Плавное растворение на последней трети жизни
            paint.color = p.color
            paint.alpha = if (life > fadeStart) {
                (255 * (lifeEnd - life) / (lifeEnd - fadeStart)).toInt().coerceIn(0, 255)
            } else 255

            canvas.save()
            canvas.translate(p.x, p.y)
            canvas.rotate(p.angle)

            if (p.isCircle) {
                // Кружочки просто летят и падают
                canvas.drawCircle(0f, 0f, p.size / 2f, paint)
            } else {
                // Полоска «кувыркается»: сжатие по ширине имитирует переворот в воздухе
                val scaleX = abs(cos(p.flip)).coerceAtLeast(0.12f)
                canvas.scale(scaleX, 1f)
                canvas.drawRoundRect(
                    -p.size / 2f, -p.size * 0.9f,
                    p.size / 2f, p.size * 0.9f,
                    p.size * 0.25f, p.size * 0.25f,
                    paint
                )
            }
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
