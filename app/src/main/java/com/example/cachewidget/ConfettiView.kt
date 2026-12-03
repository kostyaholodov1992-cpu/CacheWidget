package com.example.cachewidget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup

/**
 * ДИАГНОСТИЧЕСКАЯ версия: рисует один неподвижный красный круг
 * и пишет в журнал всё о своём старте. По журналу сразу видно,
 * вызывается ли ConfettiView и какие размеры он получил.
 */
class ConfettiView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFF0000.toInt()
    }
    private var started = false

    fun burst() {
        post {
            if (!started) {
                started = true
                val w = width
                val h = height
                Logger.log(
                    context as? android.app.Activity ?: return@post,
                    Logger.Level.INFO,
                    "КОНФЕТТИ: старт, размер вида ${w}x${h}"
                )
                invalidate()
                val a = android.animation.ValueAnimator.ofFloat(1f, 1f)
                a.duration = 8000
                a.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        (parent as? ViewGroup)?.removeView(this@ConfettiView)
                    }
                })
                a.start()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Красный круг радиусом в четверть ширины экрана, живёт 8 секунд
        canvas.drawCircle(width / 2f, height / 2f, width * 0.25f, paint)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
    }
}
