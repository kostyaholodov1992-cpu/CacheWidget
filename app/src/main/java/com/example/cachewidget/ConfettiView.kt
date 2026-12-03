package com.example.cachewidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Салют из ленточек: прямоугольники с вращением и инерцией.
 * Работает независимо от системных настроек анимаций.
 */
class ConfettiView(context: Context) : View(context) {

    private class Particle {
        var x = 0f; var y = 0f
        var vx = 0f; var vy = 0f
        var color = 0
        var width = 0f; var height = 0f
        var rotation = 0f; var vRotation = 0f
    }

    private val particles = mutableListOf<Particle>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val handler = Handler(Looper.getMainLooper())
    private var lastTime = 0L
    private var elapsed = 0f
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.uptimeMillis()
            val dt = (now - lastTime) / 1000f
            lastTime = now
            elapsed += dt

            val w = width.toFloat().coerceAtLeast(1f)
            val h = height.toFloat().coerceAtLeast(1f)

            for (p in particles) {
                // Физика движения
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vy += h * 0.15f * dt
                p.vx *= 0.99f
                p.vy *= 0.995f

                // Физика вращения
                p.rotation += p.vRotation * dt
                p.vRotation *= 0.98f
            }

            // Затухание прозрачности в последние полсекунды
            alpha = if (elapsed > 3.5f) ((4f - elapsed) / 0.5f).coerceIn(0f, 1f) else 1f
            postInvalidateOnAnimation()

            if (elapsed < 4f) {
                handler.postDelayed(this, 16)
            } else {
                (parent as? ViewGroup)?.removeView(this@ConfettiView)
            }
        }
    }

    fun burst() {
        post {
            if (running) return@post
            running = true

            val w = width.toFloat().coerceAtLeast(1f)
            val h = height.toFloat().coerceAtLeast(1f)
            val cx = w / 2f
            val cy = h * 0.4f

            val colors = intArrayOf(
                0xFFF44336.toInt(), 0xFFFFB300.toInt(), 0xFF4CAF50.toInt(),
                0xFF2196F3.toInt(), 0xFF9C27B0.toInt(), 0xFFFFEB3B.toInt(),
                0xFF9E9E9E.toInt(), 0xFF607D8B.toInt()
            )

            particles.clear()
            repeat(80) {
                val p = Particle()
                val angle = (-Math.PI / 2.0) + (Random.nextDouble() - 0.5) * Math.PI * 1.4
                val speed = w * (0.08f + Random.nextFloat() * 0.15f)

                p.x = cx
                p.y = cy
                p.vx = (cos(angle) * speed).toFloat()
                p.vy = (sin(angle) * speed).toFloat()
                p.color = colors[Random.nextInt(colors.size)]

                // Размеры ленточки: вытянутый прямоугольник
                val baseW = w * 0.03f
                val baseH = w * 0.12f
                p.width = baseW + Random.nextFloat() * baseW * 0.5f
                p.height = baseH + Random.nextFloat() * baseH * 0.5f

                // Начальное вращение и скорость вращения
                p.rotation = (Random.nextFloat() - 0.5f) * 3.14f * 2f
                p.vRotation = (Random.nextFloat() - 0.5f) * 15f

                particles.add(p)
            }

            lastTime = SystemClock.uptimeMillis()
            handler.postDelayed(tick, 16)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (p in particles) {
            paint.color = p.color

            // Рисуем прямоугольник вокруг центра (0,0) и поворачиваем его
            rect.set(-p.width / 2f, -p.height / 2f, p.width / 2f, p.height / 2f)

            canvas.save()
            canvas.translate(p.x, p.y)
            canvas.rotate(p.rotation)
            canvas.drawRect(rect, paint)
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        running = false
        handler.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }
}
