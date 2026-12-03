package com.example.cachewidget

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

/**
 * Круговой индикатор: «баранка» с дорожкой и анимированным заполнением.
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
    private val rect = RectF()
    private val animator = ValueAnimator()

    // 0..100
    var progressValue = 0f
        private set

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

    fun setProgressAnimated(value: Int, color: Int? = null) {
        color?.let { fillPaint.color = it }
        animator.cancel()
        animator.setFloatValues(progressValue, value.toFloat())
        animator.start()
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
    }
}
