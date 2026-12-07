package com.example.cachewidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import java.util.Locale

class ChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private var values: List<Long> = emptyList()
    private var labels: List<String> = emptyList()

    private val dp = resources.displayMetrics.density

    init {
        labelPaint.textSize = 11f * dp
        valuePaint.textSize = 10f * dp
    }

    fun setColors(barColor: Int, textColor: Int) {
        barPaint.color = barColor
        // Полупрозрачная дорожка под столбиком — в цвет текста темы
        trackPaint.color = (0x30 shl 24) or (textColor and 0x00FFFFFF)
        labelPaint.color = textColor
        valuePaint.color = textColor
        labelPaint.alpha = 160
        invalidate()
    }

    fun setData(values: List<Long>, labels: List<String>) {
        this.values = values
        this.labels = labels
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return

        val n = values.size
        val labelH = 16f * dp
        val valueH = 13f * dp
        val chartH = (height - labelH - valueH).coerceAtLeast(0f)
        val maxV = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val slot = width / n.toFloat()
        val barW = (slot * 0.5f).coerceAtMost(48f * dp)

        for (i in 0 until n) {
            val cx = slot * i + slot / 2f
            val left = cx - barW / 2f
            val right = cx + barW / 2f

            // Дорожка на всю высоту: пустые дни тоже видны
            canvas.drawRoundRect(
                RectF(left, valueH, right, valueH + chartH),
                6f * dp, 6f * dp, trackPaint
            )

            val frac = values[i].toFloat() / maxV
            val barH = (chartH * frac).coerceAtLeast(3f * dp)
            canvas.drawRoundRect(
                RectF(left, valueH + chartH - barH, right, valueH + chartH),
                6f * dp, 6f * dp, barPaint
            )

            if (i < labels.size) {
                canvas.drawText(labels[i], cx, height - 4f * dp, labelPaint)
            }
            if (values[i] > 0) {
                canvas.drawText(shortBytes(values[i]), cx, valueH + chartH - barH - 3f * dp, valuePaint)
            }
        }
    }

    private fun shortBytes(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(Locale.US, "%.1fG", bytes / 1073741824.0)
        else -> String.format(Locale.US, "%.0fM", bytes / 1048576.0)
    }
}
