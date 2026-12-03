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
 * Полноэкранный слой конфетти: добавляется поверх интерфейса,
 * выпускает частицы из центра экрана и удаляет себя по окончании.
 * Не перехватывает касания — под ним всё кликабельно.
 */
class ConfettiView(context: Context) : View(context) {

    private class Particle {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var color = 0
        var size = 0f          // длина ленточки
        var angle = 0f         // текущий угол поворота
        var spin = 0f          // скорость вращения
    }

    private val particles = mutableListOf<Particle>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private var anim: ValueAnimator? = null
    private var lastFraction = 0f

    /** Запускает салют. Вызывать после того, как вид добавлен в разметку. */
    fun burst() {
        post { startInternal() }
    }

    private fun startInternal() {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)

        // Точка выстрела: центр экрана, чуть выше середины
        val cx = w / 2f
        val cy = h * 0.4f

        val colors = intArrayOf(
            0xFFF44336.toInt(), 0xFFFFB300.toInt(), 0xFF4CAF50.toInt(),
            0xFF2196F3.toInt(), 0xFF9C27B0.toInt(), 0xFFFFEB3B.toInt()
        )

        particles.clear()
        repeat(120) {
            val p = Particle()
            // Разброс по кругу, в основном вверх и в стороны
            val angle = (-Math.PI / 2.0) + (Random.nextDouble() - 0.5) * Math.PI * 1.4
            // Умеренная скорость: доли экрана в секунду, чтобы не улетали мгновенно
            val speed = w * (0.12f + Random.nextFloat() * 0.35f)
            p.x = cx
            p.y = cy
            p.vx = (cos(angle) * speed).toFloat()
            p.vy = (sin(angle) * speed).toFloat()
            p.color = colors[Random.nextInt(colors.size)]
            p.size = w * (0.010f + Random.nextFloat() * 0.014f) // 10–24 px на типичном экране
            p.angle = Random.nextFloat() * 360f
            p.spin = (Random.nextFloat() - 0.5f) * 720f // до трёх оборотов в секунду
            particles.add(p)
        }

        lastFraction = 0f
        anim?.cancel()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 2500
        a.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            override fun onAnimationUpdate(animation: ValueAnimator) {
                val fraction = animation.animatedValue as Float
                // Реальное время между кадрами, чтобы физика не зависела от FPS
                val dt = (fraction - lastFraction) * (a.duration / 1000f)
                lastFraction = fraction

                for (p in particles) {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    // Гравитация мягкая, воздух тормозит горизонтальный полёт:
                    // конфетти висит в воздухе, а не выстреливает за экран
                    p.vy += h * 0.35f * dt
                    p.vx *= 0.985f
                    p.vy *= 0.995f
                    p.angle += p.spin * dt
                }
                // К концу салют растворяется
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
            // Ленточка: вытянутый прямоугольник, вращающийся в полёте
            val save = canvas.save()
            canvas.rotate(p.angle, p.x, p.y)
            canvas.drawRect(p.x - p.size / 2f, p.y - p.size / 4f,
                p.x + p.size / 2f, p.y + p.size / 4f, paint)
            canvas.restoreToCount(save)
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }
}
