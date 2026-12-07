package com.example.cachewidget

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class StatsActivity : AppCompatActivity() {

    private val dp get() = resources.displayMetrics.density

    // Цвет кнопок приложения — берём из темы, чтобы статистика совпадала с интерфейсом
    private fun accentColor(): Int {
        val tv = android.util.TypedValue()
        theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, tv, true)
        return tv.data
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stats)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val chart = findViewById<ChartView>(R.id.chart)
        chart.setColors(
            accentColor(),
            ContextCompat.getColor(this, R.color.text_primary)
        )
        val week = StatsStore.getWeek(this)
        chart.setData(week.map { it.totalBytes }, week.map { it.label })

        // Счётчик «освобождено за всё время»: мегабайты, а от гигабайта — гигабайты
        findViewById<TextView>(R.id.tv_total_freed).text = StatsStore.formatMb(
            getSharedPreferences("settings", MODE_PRIVATE).getLong("freed_total_bytes", 0L)
        )

        val top = findViewById<LinearLayout>(R.id.top_container)
        top.removeAllViews()
        val eaters = StatsStore.getTopEaters(this)
        if (eaters.isEmpty()) {
            top.addView(TextView(this).apply {
                text = "Пока пусто — сделайте скан, и сюда попадут самые прожорливые приложения."
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@StatsActivity, R.color.text_primary))
                alpha = 0.7f
            })
        } else {
            val max = eaters[0].bytes.coerceAtLeast(1L)
            for ((i, e) in eaters.withIndex()) top.addView(makeRow(i, e, max))
        }

        findViewById<Button>(R.id.btn_reset).setOnClickListener { confirmReset() }
    }

    private fun makeRow(index: Int, app: StatsStore.TopApp, maxBytes: Long): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
        }

        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Настоящий ярлык приложения: по пакету достаём иконку из системы.
        // Если приложение уже удалено — ставим стандартную заглушку
        val iconView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                (40 * dp).toInt(), (40 * dp).toInt()
            ).apply { setMargins(0, 0, (12 * dp).toInt(), 0) }
            try {
                setImageDrawable(packageManager.getApplicationIcon(app.pkg))
            } catch (_: Exception) {
                setImageDrawable(ContextCompat.getDrawable(
                    this@StatsActivity, android.R.drawable.sym_def_app_icon
                ))
            }
        }
        line.addView(iconView)

        line.addView(TextView(this).apply {
            text = "${index + 1}. ${app.name}"
            textSize = 15f
            setTextColor(ContextCompat.getColor(this@StatsActivity, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        line.addView(TextView(this).apply {
            text = StatsStore.formatBytes(app.bytes)
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@StatsActivity, R.color.text_primary))
            alpha = 0.7f
        })
        row.addView(line)

        // Полоска — доля от лидера недели. Отступ слева 52dp — ровно под
        // иконку с отступом, чтобы полоска выравнивалась по названию
        val barHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (6 * dp).toInt()
            ).apply { setMargins((52 * dp).toInt(), (4 * dp).toInt(), 0, 0) }
            setBackgroundColor(
                (0x2A shl 24) or (ContextCompat.getColor(this@StatsActivity, R.color.text_primary) and 0x00FFFFFF)
            )
        }
        val bar = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(accentColor())
        }
        barHolder.addView(bar)
        row.addView(barHolder)

        // Ширина полоски — после того как контейнер замерен
        barHolder.post {
            bar.layoutParams = (bar.layoutParams as FrameLayout.LayoutParams).apply {
                width = (barHolder.width.toLong() * app.bytes / maxBytes)
                    .coerceAtLeast((6 * dp).toInt().toLong())
                    .toInt()
            }
        }

        return row
    }

    private fun confirmReset() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Сбросить статистику?")
            .setMessage("Обнулится счётчик «освобождено за всё время» и недельный график. Отменить это нельзя.")
            .setPositiveButton("Сбросить") { _, _ ->
                StatsStore.clearAll(this)
                render()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
