package com.example.cachewidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Салют из извивающихся ленточек: каждая рисуется волнистой полосой,
 * которая кувыркается в полёте и сужается к кончику.
 * Работает независимо от системных настроек анимаций.
 */
class ConfettiView(context: Context) : View(context) {

    private class Ribbon {
        var x = 0f; var y = 0f
        var vx = 0f; var vy = 0f
        var color = 0
        var length = 0f      // длина ленточки
        var width = 0f       // ширина полосы
        var angle = 0f       // направление, вдоль которого лежит лента
        var spin = 0f        // скорость кувырканья
        var phase = 0f       // фаза волны
        var waveSpeed = 0f   // скорость волны
        var waveAmp = 0f     // размах волны
    }

    private val ribbons = mutableListOf<Ribbon>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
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

            for (r in ribbons) {
                r.x += r.vx * dt
                r.y += r.vy * dt
                r.vy += h * 0.15f * dt
                r.vx *= 0.99f
                r.vy *= 0.995f
                r.angle += r.spin * dt
                r.phase += r.waveSpeed * dt
            }

            // Затухание в последние полсекунды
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
                0xFFFF7043.toInt(), 0xFF26C6DA.toInt()
            )

            ribbons.clear()
            repeat(50) {
                val r = Ribbon()
                val angle = (-Math.PI / 2.0) + (Random.nextDouble() - 0.5) * Math.PI * 1.4
                val speed = w * (0.08f + Random.nextFloat() * 0.15f)

                r.x = cx
                r.y = cy
                r.vx = (cos(angle) * speed).toFloat()
                r.vy = (sin(angle) * speed).toFloat()
                r.color = colors[Random.nextInt(colors.size)]

                // Размеры ленточки: длинная и узкая
                r.length = w * (0.12f + Random.nextFloat() * 0.10f)
                r.width = w * (0.006f + Random.nextFloat() * 0.004f)

                r.angle = Random.nextFloat() * 360f
                r.spin = (Random.nextFloat() - 0.5f) * 180f
                r.phase = Random.nextFloat() * 360f
                r.waveSpeed = (180f + Random.nextFloat() * 240f)
                r.waveAmp = r.width * (1.5f + Random.nextFloat() * 2f)

                ribbons.add(r)
            }

            lastTime = SystemClock.uptimeMillis()
            handler.postDelayed(tick, 16)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (r in ribbons) {
            drawRibbon(canvas, r)
        }
    }

    /** Рисует одну волнистую ленту: изгибается синусоидой и сужается к кончику. */
    private fun drawRibbon(canvas: Canvas, r: Ribbon) {
        val dirX = cos(Math.toRadians(r.angle.toDouble())).toFloat()
        val dirY = sin(Math.toRadians(r.angle.toDouble())).toFloat()
        // Перпендикуляр — вдоль него идёт волна
        val perpX = -dirY
        val perpY = dirX

        val segments = 12
        val half = r.length / 2f

        path.rewind()

        // Верхняя кромка от хвоста к кончику
        for (i in 0..segments) {
            val t = i / segments.toFloat()          // 0..1 вдоль ленты
            val along = -half + r.length * t
            val taper = 0.25f + 0.75f * t           // сужение к кончику
            val wave = sin(Math.toRadians((r.phase + t * 260f).toDouble())).toFloat() * r.waveAmp
            val px = r.x + dirX * along + perpX * (wave - r.width * taper / 2f)
            val py = r.y + dirY * along + perpY * (wave - r.width * taper / 2f)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        // Нижняя кромка обратно от кончика к хвосту
        for (i in segments downTo 0) {
            val t = i / segments.toFloat()
            val along = -half + r.length * t
            val taper = 0.25f + 0.75f * t
            val wave = sin(Math.toRadians((r.phase + t * 260f).toDouble())).toFloat() * r.waveAmp
            val px = r.x + dirX * along + perpX * (wave + r.width * taper / 2f)
            val py = r.y + dirY * along + perpY * (wave + r.width * taper / 2f)
            path.lineTo(px, py)
        }
        path.close()

        paint.color = r.color
        canvas.drawPath(path, paint)
    }

    override fun onDetachedFromWindow() {
        running = false
        handler.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }
}
