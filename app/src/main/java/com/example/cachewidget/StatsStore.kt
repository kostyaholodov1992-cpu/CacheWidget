package com.example.cachewidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object StatsStore {

    private const val PREFS = "stats"

    data class DayStat(val label: String, val totalBytes: Long)
    data class TopApp(val name: String, val pkg: String, val bytes: Long)

    private fun dayKey(cal: Calendar): String {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    /**
     * Дневной снимок: суммарный кэш + топ-15 приложений.
     * Вызывается после каждого скана; за один день хранится последний снимок.
     * Для каждого приложения запоминаем и имя, и пакет — по пакету потом
     * достанем настоящий ярлык для топа прожорливых.
     */
    fun recordSnapshot(context: Context, apps: List<AppInfo>) {
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val root = JSONObject()
            root.put("total", apps.sumOf { it.cacheBytes })

            val arr = JSONArray()
            apps.sortedByDescending { it.cacheBytes }.take(15).forEach { app ->
                val o = JSONObject()
                o.put("name", app.name)
                o.put("pkg", app.packageName)
                o.put("bytes", app.cacheBytes)
                arr.put(o)
            }
            root.put("apps", arr)

            prefs.edit().putString("day_" + dayKey(Calendar.getInstance()), root.toString()).apply()

            // Храним на неделю вперёд: до воскресенья текущей недели включительно,
            // записи из прошлых недель чистим
            val cal = Calendar.getInstance()
            val daysFromMonday = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Пн=0, Вс=6
            cal.add(Calendar.DAY_OF_MONTH, -(daysFromMonday + 6)) // воскресенье прошлой недели
            val cutKey = "day_" + dayKey(cal)
            for (k in prefs.all.keys.toList()) {
                if (k.startsWith("day_") && k < cutKey) prefs.edit().remove(k).apply()
            }
        } catch (_: Exception) {}
    }

    /** Текущая календарная неделя: от понедельника до воскресенья,
     *  понедельник — первый столбик. Будние дни вперёд покажут 0 (серый столбик). */
    fun getWeek(context: Context): List<DayStat> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val fmt = SimpleDateFormat("EEE", Locale("ru"))
        val result = mutableListOf<DayStat>()

        // Понедельник текущей недели: откатываемся на (день_недели + 5) % 7 дней.
        // Calendar.MONDAY = 2, поэтому Пн → 0, Вт → 1, … Вс → 6
        val monday = Calendar.getInstance()
        monday.add(Calendar.DAY_OF_MONTH, -((monday.get(Calendar.DAY_OF_WEEK) + 5) % 7))

        for (i in 0 until 7) {
            val cal = monday.clone() as Calendar
            cal.add(Calendar.DAY_OF_MONTH, i)
            val total = try {
                prefs.getString("day_" + dayKey(cal), null)
                    ?.let { JSONObject(it).optLong("total") } ?: 0L
            } catch (_: Exception) { 0L }
            val label = fmt.format(cal.time).replaceFirstChar { it.uppercase(Locale("ru")) }
            result.add(DayStat(label, total))
        }
        return result
    }

    /**
     * Топ прожорливых: максимум кэша приложения за неделю.
     * Группируем по пакету, запоминаем свежее имя приложения.
     */
    fun getTopEaters(context: Context): List<TopApp> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val maxByPkg = mutableMapOf<String, TopApp>()
        val cut = Calendar.getInstance()
        cut.add(Calendar.DAY_OF_MONTH, -7)
        val cutKey = "day_" + dayKey(cut)
        for ((k, v) in prefs.all) {
            if (!k.startsWith("day_") || k < cutKey) continue
            val text = v as? String ?: continue
            try {
                val arr = JSONObject(text).optJSONArray("apps") ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("pkg")
                    if (pkg.isEmpty()) continue
                    val name = o.optString("name", pkg)
                    val b = o.optLong("bytes")
                    val existing = maxByPkg[pkg]
                    if (existing == null || b > existing.bytes) {
                        maxByPkg[pkg] = TopApp(name, pkg, b)
                    }
                }
            } catch (_: Exception) {}
        }
        return maxByPkg.values.sortedByDescending { it.bytes }.take(5)
    }

    /** Полный сброс: недельные снимки + счётчик «освобождено за всё время». */
    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        // Ключ счётчика живёт в основных настройках — чистим и его
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().remove("freed_total_bytes").apply()
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1048576L -> String.format(Locale.US, "%.2f MB", bytes / 1048576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes Б"
    }

    /**
     * Счётчик «освобождено за всё время»: до гигабайта — мегабайты,
     * от гигабайта — гигабайты. Байты и килобайты не показываем никогда.
     */
    fun formatMb(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / 1048576.0)
    }
}
