package com.example.cachewidget

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File
import java.util.Locale

/**
 * Память последнего скана: живёт вне активити, поэтому переживает
 * пересоздание экрана — смену темы, системный тёмный режим, поворот.
 * AppInfo-объекты здесь те же самые, что и в списках активити:
 * обновление кэша после очистки видно обоим сразу.
 */
object ScanMemory {
    var userApps: MutableList<AppInfo>? = null
    var systemApps: MutableList<AppInfo>? = null
    var showUser = true
    var showSystem = true
    @Volatile var hasData = false

    // Свежий скан готов, но экран его ещё не показал:
    // активити пересоздалась посреди скана — новая заберёт результат
    @Volatile var pendingShow = false

    // Скан идёт в фоне — живёт вне активити, чтобы пересозданный экран
    // не запустил второй скан параллельно первому
    @Volatile var scanInProgress = false
}

class MainActivity : AppCompatActivity() {

    enum class ScanKind { USER, SYSTEM, ALL }

    /**
     * Волна на кнопке: аниматор + полоска света + обёртка.
     * У каждой кнопки скана свой экземпляр — во время её скана
     * бежит её волна, остальные молчат
     */
    private class ShimmerHandle {
        var animator: ValueAnimator? = null
        var bar: View? = null

        fun start() { animator?.start() }

        fun stop() {
            animator?.cancel()
            bar?.alpha = 0f
        }
    }

    companion object {
        // Минимальный размер кэша, чтобы приложение попало в список (1 МБ)
        private const val MIN_CACHE_BYTES: Long = 1024L * 1024L

        // Пауза перед замером кэша: системе нужно время обновить статистику хранилища
        private const val MEASURE_DELAY_MS = 600L

        // Сколько живёт сводка после скана, прежде чем раствориться
        private const val SCAN_STATUS_TIMEOUT_MS = 3000L

        // Сколько живёт «Готово!» после очистки
        private const val DONE_STATUS_TIMEOUT_MS = 5000L

        // Ключ для суммарно освобождённого кэша (для достижений)
        private const val KEY_FREED_TOTAL = "freed_total_bytes"

        // Первое достижение: 1 ГБ суммарно освобождённого кэша
        private const val ACHIEVEMENT_BYTES: Long = 1024L * 1024L * 1024L

        // Столько тапов по кольцу — и полетит конфетти
        private const val RING_TAPS_FOR_CONFETTI = 5

        // Шкала кольца кэша: движение начинается с START,
        // полный круг — на FULL. 50 МБ — старт дуги, 1 ГБ — конец
        const val RING_START_BYTES: Long = 50L * 1024L * 1024L
        const val RING_FULL_BYTES: Long = 1024L * 1024L * 1024L // 1 ГБ

        private const val PREFS_NAME = "settings"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_MANUAL = "manual_mode"
        private const val THEME_DARK = "dark"
        private const val THEME_LIGHT = "light"
        private const val THEME_AUTO = "auto"
    }

    private lateinit var adapter: AppAdapter
    private val apps = mutableListOf<AppInfo>()

    private val userAppsCache = mutableListOf<AppInfo>()
    private val systemAppsCache = mutableListOf<AppInfo>()

    private var showUser = true
    private var showSystem = true

    private var clearList = listOf<AppInfo>()

    private var clearIndex = 0
    private var token = 0
    private var advancedToken = -1
    private val handler = Handler(Looper.getMainLooper())

    // Суммарно реально освобождённый кэш за текущую очистку (по замерам до/после)
    private var freedTotal = 0L

    private var pendingClear = false

    // Пошаговый проводник по разрешениям
    private var permissionGuideActive = false
    private var currentPermissionStep = -1

    // Сколько раз уже ходили в «ограниченные настройки»: чётный шаг — доступность,
    // нечётный — страница приложения. Пункт в ⋮ появляется только после запрета
    private var restrictedAttempts = 0

    // Пользователь получил «Доступ запрещен» — теперь открываем страницу приложения с ⋮
    private var pendingRestrictedUnlock = false

    private var overlayView: LinearLayout? = null
    private var overlayText: TextView? = null

    // Элементы анимированного оверлея
    private var overlayProgressBar: ProgressBar? = null
    private var overlayProgressText: TextView? = null
    private var overlayStopButton: Button? = null
    private var stopPulse: ObjectAnimator? = null

    // Тикающий счётчик: цифра «Освобождено» растёт плавно, а не прыгает
    private var freedTicker: ValueAnimator? = null
    private var shownFreed = 0L

    private lateinit var prefs: SharedPreferences

    private lateinit var checkBoxSelectAll: CheckBox
    private lateinit var selectedCount: TextView

    // Вторая строка статуса: «(установленных …, системных …)» после скана,
    // «Очищено приложений …» после очистки
    private lateinit var tvStatusSub: TextView

    // Отложенное скрытие временных статусов (сводка скана, «Готово!»)
    private var statusTimeoutRunnable: Runnable? = null

    // Карточки статистики
    private lateinit var tvCachePercent: TextView
    private lateinit var tvCacheUsed: TextView

    private lateinit var tvStoragePercent: TextView
    private lateinit var tvStorageUsed: TextView
    private lateinit var tvStorageTotal: TextView

    // Кольца прогресса
    private lateinit var ringCache: ProgressRing
    private lateinit var ringStorage: ProgressRing

    // Иконки-анимации на кольцах: корзина и диск
    private lateinit var iconTrash: TrashIconView
    private lateinit var iconDisk: DiskIconView

    // Счётчик тапов по кольцу для конфетти
    private var ringTaps = 0

    private lateinit var recycler: RecyclerView

    // Аниматоры шиммера, чтобы отменить их при закрытии экрана
    private val shimmerAnimators = mutableListOf<ValueAnimator>()

    // Своя волна для каждой кнопки скана: бежит по той, чей скан запущен
    private lateinit var shimmerUser: ShimmerHandle
    private lateinit var shimmerSystem: ShimmerHandle

    // Анимация точек в статусе «Сканирую...»
    private var scanDotsRunnable: Runnable? = null
    private var scanDotsCount = 0

    private val nextReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ClearCacheAccessibilityService.ACTION_CLEAR_NEXT) advance()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        applySavedTheme()

        // Восстанавливаем ручной режим из настроек
        ClearCacheAccessibilityService.manualMode = prefs.getBoolean(KEY_MANUAL, false)

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        installCrashLogger()
        showLastErrorIfAny()
        supportActionBar?.hide()

        Logger.log(this, Logger.Level.INFO, "=== Запуск приложения ===")

        checkBoxSelectAll = findViewById(R.id.checkBoxSelectAll)
        selectedCount = findViewById(R.id.selectedCount)
        tvStatusSub = findViewById(R.id.tv_status_sub)

        // Кольца из разметки называются pb_cache и pb_storage
        ringCache = findViewById(R.id.pb_cache)
        ringStorage = findViewById(R.id.pb_storage)

        // Спокойный тон, пока нет данных
        ringCache.setToneColor(ContextCompat.getColor(this, R.color.tone_calm))
        ringStorage.setToneColor(ContextCompat.getColor(this, R.color.tone_calm))

        // Кольцо кэша красит дугу по секторам циферблата само,
        // у хранилища остаётся прежний однотонный режим
        ringCache.useSectors = true

        // Корзина и диск на кольцах: красим под тему
        iconTrash = findViewById(R.id.iv_cache_icon)
        iconDisk = findViewById(R.id.iv_storage_icon)
        iconTrash.setColors(
            ContextCompat.getColor(this, R.color.text_primary),
            ContextCompat.getColor(this, R.color.tone_calm)
        )
        iconDisk.setColors(
            ContextCompat.getColor(this, R.color.text_primary),
            ContextCompat.getColor(this, R.color.tone_calm)
        )

        // Пять тапов по кольцу — конфетти
        ringCache.setOnClickListener { onRingTapped(ringCache) }
        ringStorage.setOnClickListener { onRingTapped(ringStorage) }

        tvCachePercent = findViewById(R.id.tv_cache_percent)
        tvCacheUsed = findViewById(R.id.tv_cache_used)

        tvStoragePercent = findViewById(R.id.tv_storage_percent)
        tvStorageUsed = findViewById(R.id.tv_storage_used)
        tvStorageTotal = findViewById(R.id.tv_storage_total)

        adapter = AppAdapter(
            apps,
            onAppClick = { app ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:${app.packageName}"))
                startActivity(intent)
            },
            onHeaderClick = { header ->
                if (header.name.startsWith("Установленные")) {
                    showUser = !showUser
                } else if (header.name.startsWith("Системные")) {
                    showSystem = !showSystem
                }
                refreshDisplay()
            },
            onSelectionChanged = ::onSelectionChanged
        )

        recycler = findViewById<RecyclerView>(R.id.recycler_apps).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }

        checkBoxSelectAll.setOnCheckedChangeListener { _, _ ->
            adapter.toggleAll()
        }

        // После пересоздания активити (смена темы, тёмный режим) возвращаем
        // последний скан — повторное сканирование не требуется
        synchronized(ScanMemory) {
            ScanMemory.userApps?.let { userAppsCache.addAll(it) }
            ScanMemory.systemApps?.let { systemAppsCache.addAll(it) }
            showUser = ScanMemory.showUser
            showSystem = ScanMemory.showSystem
        }
        if (ScanMemory.hasData) {
            clearList = userAppsCache + systemAppsCache
            refreshDisplay()
            updateCacheStats()
        }

        // У каждой кнопки скана — своя волна, спящая до своего часа.
        // «Очистить» живёт с волной постоянно
        shimmerUser = addShimmer(findViewById(R.id.btn_scan), autoStart = false)
        shimmerSystem = addShimmer(findViewById(R.id.btn_scan_system), autoStart = false)
        addShimmer(findViewById(R.id.btn_clear))

        // «Сканировать (установленные)» — пользовательские плюс обновлённые
        // системные (Chrome и другие, пришедшие апдейтом из Play).
        // «Сканировать (системные)» — только заводские без апдейтов.
        // Каждый скан выгружает только свой раздел
        findViewById<Button>(R.id.btn_scan).setOnClickListener { scanApps(ScanKind.USER) }
        findViewById<Button>(R.id.btn_scan_system).setOnClickListener { scanApps(ScanKind.SYSTEM) }

        findViewById<ImageButton>(R.id.btn_menu).setOnClickListener { view ->
            showMenu(view)
        }

        findViewById<View>(R.id.btn_clear).setOnClickListener { startClearing() }


        ContextCompat.registerReceiver(
            this, nextReceiver,
            IntentFilter(ClearCacheAccessibilityService.ACTION_CLEAR_NEXT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        // Пошаговый проводник по разрешениям
        if (missingPermissions().isNotEmpty()) startPermissionGuide()

        // Точка на иконке живёт в уведомлении — на Android 13+ нужно явное согласие
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 100)
        }

        updateStorageStats()
        updateCacheStats()

        // Если запуск с плитки — сразу начинаем очистку
        handleAutoStart(intent)

        // Раз в 6 часов перепроверяем кэш и держим точку на иконке актуальной
        PeriodicBadgeWorker.schedule(this)
    }

    // Приём команды, когда MainActivity уже открыта (работает благодаря singleTop)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutoStart(intent)
    }

    private fun handleAutoStart(intent: Intent?) {
        if (intent?.getBooleanExtra("auto_start_clear", false) == true) {
            intent.removeExtra("auto_start_clear") // чтобы не зациклилось на каждом onResume
            startAutoClear()
        }
    }

    // Очистка всего найденного кэша без ручного выбора.
    // Скан теперь асинхронный, поэтому продолжаем уже после того,
    // как списки наполнились — через колбэк
    private fun startAutoClear() {
        // Не мешаем уже идущей очистке
        if (ClearCacheAccessibilityService.isRunning) return

        scanApps {
            // Берём всё найденное: и пользовательские, и системные
            val all = (userAppsCache + systemAppsCache).filter { it.cacheBytes > 0 }
            if (all.isEmpty()) {
                setStatus("Кэша для очистки не найдено")
                Toast.makeText(this, "Кэша для очистки не найдено", Toast.LENGTH_SHORT).show()
                return@scanApps
            }

            // Отмечаем всё в адаптере, чтобы UI выглядел согласованно
            if (!adapter.allSelected) {
                adapter.toggleAll()
                onSelectionChanged()
            }

            // Дальше — обычный путь очистки со всеми проверками разрешений
            startClearing()
        }
    }

    // --- Статус в две строки ---

    /**
     * Главная строка статуса — жирная, по центру.
     * Если передана sub — под ней появляется серая строка,
     * если нет — вторая строка прячется, чтобы не висела пустой.
     */
    private fun setStatus(main: String, sub: String? = null) {
        // Новый статус отменяет запланированное скрытие:
        // если пользователь уже начал новое действие, свежий текст не пострадает
        stopStatusTimeout()

        findViewById<TextView>(R.id.tv_status).text = main
        if (sub != null) {
            tvStatusSub.visibility = View.VISIBLE
            tvStatusSub.text = sub
        } else {
            tvStatusSub.visibility = View.GONE
        }
    }

    /**
     * Временный статус живёт несколько секунд и растворяется,
     * чтобы не висеть на экране постоянно.
     */
    private fun startStatusTimeout(delayMs: Long) {
        stopStatusTimeout()
        val r = object : Runnable {
            override fun run() {
                statusTimeoutRunnable = null
                // Подстраховка: не стираем, если уже пошёл новый скан или очистка
                if (!ScanMemory.scanInProgress && !ClearCacheAccessibilityService.isRunning) {
                    findViewById<TextView>(R.id.tv_status).text = ""
                    tvStatusSub.visibility = View.GONE
                }
            }
        }
        statusTimeoutRunnable = r
        handler.postDelayed(r, delayMs)
    }

    private fun stopStatusTimeout() {
        statusTimeoutRunnable?.let { handler.removeCallbacks(it) }
        statusTimeoutRunnable = null
    }

    // --- Пошаговый проводник по разрешениям ---

    // Список недостающих разрешений:
    // 0 — статистика, 3 — разблокировка «ограниченных настроек», 1 — доступность, 2 — поверх окон
    private fun missingPermissions(): List<Int> {
        val list = mutableListOf<Int>()
        if (!hasUsageAccess()) list.add(0)
        if (!isAccessibilityEnabled()) {
            // Android 13+: для приложений, установленных не из магазина,
            // тумблер доступности заблокирован, пока пользователь не подтвердит
            // «Разрешить ограниченные настройки» на странице приложения
            if (Build.VERSION.SDK_INT >= 33 && isSideloaded()) list.add(3)
            list.add(1)
        }
        if (!Settings.canDrawOverlays(this)) list.add(2)
        return list
    }

    private fun openPermissionStep(step: Int) {
        currentPermissionStep = step
        when (step) {
            0 -> startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            3 -> {
                if (restrictedAttempts == 0) {
                    // Первая попытка: объясняем, зачем нужен запрет
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Одна настройка требует подтверждения")
                        .setMessage(
                            "Пункт «Разрешить ограниченные настройки» появляется в меню ⋮ " +
                            "только после попытки включить службу.\n\n" +
                            "Сейчас открою Специальные возможности: тапни по CacheWidget — " +
                            "выскочит запрет. Это нормально и нужно! Потом вернись назад — " +
                            "я сам открою страницу приложения, где в меню ⋮ уже будет нужный пункт."
                        )
                        .setPositiveButton("Понятно, дальше") { _, _ ->
                            advanceRestrictedStep()
                        }
                        .setNegativeButton("Пропустить") { _, _ ->
                            permissionGuideActive = false
                        }
                        .show()
                } else {
                    advanceRestrictedStep()
                }
            }
            1 -> {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    putExtra(
                        Intent.EXTRA_COMPONENT_NAME,
                        ComponentName(packageName, ClearCacheAccessibilityService::class.java.name)
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
            2 -> startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    // Пункт «Разрешить ограниченные настройки» появляется в меню ⋮ только после
    // того, как пользователь пытался включить службу и получил запрет.
    // Поэтому чередуем два экрана: доступность (тап по службе → запрет)
    // и страницу приложения (там уже ждёт ⋮ с нужным пунктом)
    private fun advanceRestrictedStep() {
        currentPermissionStep = 3
        if (restrictedAttempts % 2 == 0) {
            restrictedAttempts++
            Toast.makeText(
                this,
                "Тапни по CacheWidget в списке — появится запрет. Это нужно! Потом «Назад»",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else {
            restrictedAttempts++
            Toast.makeText(
                this,
                "Теперь ⋮ вверху → «Разрешить ограниченные настройки»",
                Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    /**
     * Живой чек-лист разрешений: выполненные пункты — с зелёной галочкой
     * (как сектор на кружках), следующий — жирный со стрелкой.
     * Кнопка «Открыть» ведёт ровно туда, куда указывает подсвеченная строка.
     */
    private fun showPermissionProgress(next: Int, onOpen: () -> Unit) {
        val stepNames = mapOf(
            0 to "Доступ к данным об использовании",
            3 to "Ограниченные настройки — ⋮ вверху страницы приложения",
            1 to "Служба доступности",
            2 to "Поверх других окон"
        )
        val missing = missingPermissions()
        val done = setOf(0, 3, 1, 2).filter { it !in missing }.toSet()

        // Зелёный — как сектор на кружках, серый — для текста выполненных пунктов
        val green = ContextCompat.getColor(this, R.color.tone_calm)
        val grey = 0xFF8E8E8E.toInt()

        val sb = SpannableStringBuilder()
        for (step in listOf(0, 3, 1, 2)) {
            val label = stepNames[step] ?: continue
            when {
                step in done -> {
                    // Галочка — зелёная, текст пункта — серый: выполненное
                    // сразу видно, но не спорит со следующим шагом
                    val markStart = sb.length
                    sb.append("✓  ")
                    sb.setSpan(
                        ForegroundColorSpan(green),
                        markStart, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    val textStart = sb.length
                    sb.append(label).append("\n")
                    sb.setSpan(
                        ForegroundColorSpan(grey),
                        textStart, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                step == next -> {
                    // Следующий шаг: жирный со стрелкой — сразу видно, куда нажать
                    val start = sb.length
                    sb.append("→  ").append(label).append("\n")
                    sb.setSpan(
                        StyleSpan(Typeface.BOLD),
                        start, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                else -> sb.append("    ").append(label).append("\n")
            }
        }
        sb.append("\nПодсвеченный пункт — следующий. Нажми «Открыть», я веду.")

        MaterialAlertDialogBuilder(this)
            .setTitle("Разрешения: прогресс")
            .setMessage(sb)
            .setPositiveButton("Открыть") { _, _ -> onOpen() }
            .setNegativeButton("Позже") { _, _ -> permissionGuideActive = false }
            .show()
    }

    // Приложение установлено не из Google Play (по источнику установки)
    private fun isSideloaded(): Boolean {
        return try {
            val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                packageManager.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstallerPackageName(packageName)
            }
            installer != "com.android.vending"
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Показывает диалог с описанием всех разрешений и запускает
     * пошаговый проводник: каждый возврат в приложение открывает следующую настройку.
     */
    private fun startPermissionGuide() {
        val names = listOf(
            "Доступ к данным об использовании — чтобы видеть размер кэша приложений",
            "Служба доступности — чтобы автоматически нажимать «Очистить кэш»",
            "Поверх других окон — чтобы показывать прогресс очистки"
        )
        val missing = missingPermissions()
        val text = buildString {
            names.forEachIndexed { i, name ->
                val mark = if (i in missing) "✕" else "✓"
                appendLine("$mark  $name")
            }
            appendLine()
            append("Сейчас открою каждую настройку по очереди — просто включайте тумблеры и возвращайтесь назад. Если тумблер доступности окажется серым, на странице приложения нажмите ⋮ → «Разрешить ограниченные настройки».")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Нужны разрешения")
            .setMessage(text)
            .setPositiveButton("Начать") { _, _ ->
                permissionGuideActive = true
                missing.firstOrNull()?.let { openPermissionStep(it) }
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    // --- Меню и тема ---

    private fun showMenu(anchor: android.view.View) {
        val popup = PopupMenu(this, anchor)

        // Порядок пунктов задан явно: Тема → Статистика → Журнал →
        // Ручная очистка → Настройки доступности (внизу, как раньше).
        // Сортировку по длине убрали: она перетасовывала бы пункты
        val items = listOf(
            Pair(2, "Тема"),
            Pair(5, "Статистика"),
            Pair(4, "Журнал работы"),
            Pair(3, if (ClearCacheAccessibilityService.manualMode) "Ручная очистка: вкл ✓" else "Ручная очистка: выкл"),
            Pair(1, "Настройки доступности")
        )

        for ((id, text) in items) {
            popup.menu.add(Menu.NONE, id, Menu.NONE, text)
        }

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        putExtra(
                            Intent.EXTRA_COMPONENT_NAME,
                            ComponentName(packageName, ClearCacheAccessibilityService::class.java.name)
                        )
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                    true
                }
                2 -> {
                    showThemePanel()
                    true
                }
                5 -> {
                    startActivity(Intent(this, StatsActivity::class.java))
                    true
                }
                3 -> {
                    val newMode = !ClearCacheAccessibilityService.manualMode
                    if (newMode && !isAccessibilityEnabled()) {
                        Toast.makeText(this, "Сначала включите службу в настройках", Toast.LENGTH_LONG).show()
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        return@setOnMenuItemClickListener false
                    }
                    ClearCacheAccessibilityService.manualMode = newMode
                    prefs.edit().putBoolean(KEY_MANUAL, newMode).apply()
                    Logger.log(this, Logger.Level.INFO, "Ручной режим переключён: $newMode")
                    Toast.makeText(
                        this,
                        if (newMode) "Ручной режим включён: открой любое приложение в настройках — кэш очистится сам"
                        else "Ручной режим выключен",
                        Toast.LENGTH_LONG
                    ).show()
                    true
                }
                4 -> {
                    Logger.show(this)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun applySavedTheme() {
        val mode = when (prefs.getString(KEY_THEME, THEME_AUTO)) {
            THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun currentThemeKey(): String = when (AppCompatDelegate.getDefaultNightMode()) {
        AppCompatDelegate.MODE_NIGHT_YES -> THEME_DARK
        AppCompatDelegate.MODE_NIGHT_NO -> THEME_LIGHT
        else -> THEME_AUTO
    }

    private fun showThemePanel() {
        val current = currentThemeKey()

        // Разметка берётся из файла res/layout/dialog_theme.xml
        val container = LayoutInflater.from(this).inflate(R.layout.dialog_theme, null)

        val swDark = container.findViewById<MaterialSwitch>(R.id.sw_dark)
        val swLight = container.findViewById<MaterialSwitch>(R.id.sw_light)
        val swAuto = container.findViewById<MaterialSwitch>(R.id.sw_auto)

        // Начальные состояния ползунков
        swDark.isChecked = current == THEME_DARK
        swLight.isChecked = current == THEME_LIGHT
        swAuto.isChecked = current == THEME_AUTO

        // Пары «ползунок — ключ темы», чтобы логика не дублировалась
        val switches = listOf(
            swDark to THEME_DARK,
            swLight to THEME_LIGHT,
            swAuto to THEME_AUTO
        )

        for ((sw, key) in switches) {
            sw.setOnCheckedChangeListener { _, isChecked ->
                // Реагируем только на включение: программное выключение
                // соседних ползунков не должно зацикливать логику
                if (!isChecked) return@setOnCheckedChangeListener

                // Ползунки исключают друг друга
                for ((other, _) in switches) {
                    if (other != sw) other.isChecked = false
                }

                val mode = when (key) {
                    THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                    THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
                prefs.edit().putString(KEY_THEME, key).apply()
                Logger.log(this@MainActivity, Logger.Level.INFO, "Тема изменена: $key")
                AppCompatDelegate.setDefaultNightMode(mode)

                // Диалог закроется — это нормальное поведение
                recreate()
            }
        }

        MaterialAlertDialogBuilder(this)
            .setView(container)
            .show()
    }

    override fun onResume() {
        super.onResume()
        Logger.log(
            this,
            Logger.Level.INFO,
            "onResume: usage=${hasUsageAccess()}, a11y=${isAccessibilityEnabled()}, overlay=${Settings.canDrawOverlays(this)}"
        )

        // Подстраховка: диск крутится только во время скана.
        // Если вернулись в приложение, а скан не идёт — останавливаем
        if (!ScanMemory.scanInProgress) iconDisk.stopStepping()

        // Скан закончился, пока активити пересоздавалась (смена темы посреди
        // скана) — забираем готовый результат из памяти и показываем
        if (ScanMemory.pendingShow) {
            ScanMemory.pendingShow = false
            synchronized(ScanMemory) {
                userAppsCache.clear()
                ScanMemory.userApps?.let { userAppsCache.addAll(it) }
                systemAppsCache.clear()
                ScanMemory.systemApps?.let { systemAppsCache.addAll(it) }
                showUser = ScanMemory.showUser
                showSystem = ScanMemory.showSystem
            }
            clearList = userAppsCache + systemAppsCache
            refreshDisplay()
            updateStorageStats()
            updateCacheStats()
            StatsStore.recordSnapshot(this, clearList.filter { it.cacheBytes > 0 })
            BadgeHelper.update(this, clearList.sumOf { it.cacheBytes })
            setStatus("Приложений с кэшем: ${clearList.size}")
            startStatusTimeout(SCAN_STATUS_TIMEOUT_MS)
        }

        if (pendingClear && Settings.canDrawOverlays(this)) {
            pendingClear = false
            Toast.makeText(this, "Разрешение получено, начинаю очистку", Toast.LENGTH_SHORT).show()
            doStartClearing()
        } else if (permissionGuideActive) {
            // Проводник: после каждого возврата показываем живой чек-лист —
            // пункты с зелёными галочками уже готовы, жирный со стрелкой — следующий
            val next = missingPermissions().firstOrNull()
            if (next == null) {
                permissionGuideActive = false
                currentPermissionStep = -1
                Toast.makeText(this, "Все разрешения выданы! Запускаю скан", Toast.LENGTH_SHORT).show()
                scanApps()
            } else if (next == 3 && restrictedAttempts >= 8) {
                // Четыре полных цикла не помогли — даём ручной путь
                MaterialAlertDialogBuilder(this)
                    .setTitle("Пункт в меню ⋮ так и не появился?")
                    .setMessage(
                        "Тогда сделай вручную, это работает всегда:\n\n" +
                        "Настройки → Приложения → CacheWidget → ⋮ → «Разрешить ограниченные настройки».\n\n" +
                        "Или с главного экрана: удерживай иконку приложения → «О сведениях» → ⋮ → «Разрешить»."
                    )
                    .setPositiveButton("Продолжить попытки") { _, _ ->
                        restrictedAttempts = 0
                        advanceRestrictedStep()
                    }
                    .setNegativeButton("Настрою сам") { _, _ ->
                        permissionGuideActive = false
                    }
                    .show()
            } else {
                showPermissionProgress(next) {
                    if (next == 3) advanceRestrictedStep() else openPermissionStep(next)
                }
            }
        } else if (pendingRestrictedUnlock) {
            pendingRestrictedUnlock = false
            if (!isAccessibilityEnabled()) {
                // Запрет получен: следующий шаг — страница приложения с ⋮.
                // Выравниваем счётчик на нечётный, чтобы чередование
                // открыло именно страницу, а не доступность снова
                if (restrictedAttempts % 2 == 0) restrictedAttempts++
                showPermissionProgress(3) { advanceRestrictedStep() }
            }
        }

        // Если активити была жива и getIntent ещё содержит команду — обрабатываем
        if (intent?.getBooleanExtra("auto_start_clear", false) == true) {
            intent.removeExtra("auto_start_clear")
            startAutoClear()
        }
    }

    override fun onDestroy() {
        stopClearing(silent = true)
        for (anim in shimmerAnimators) anim.cancel()
        shimmerAnimators.clear()
        stopScanShimmer()
        stopStatusTimeout()
        try { unregisterReceiver(nextReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    // --- Ловушка крашей ---

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val stack = e.stackTrace.take(8).joinToString("\n") { it.toString() }
                File(filesDir, "error_log.txt")
                    .writeText("${e.javaClass.simpleName}: ${e.message}\n$stack")
            } catch (_: Exception) {}
            previous?.uncaughtException(t, e)
        }
    }

    private fun showLastErrorIfAny() {
        try {
            val f = File(filesDir, "error_log.txt")
            if (f.exists()) {
                setStatus(f.readText().take(400))
                f.delete()
            }
        } catch (_: Exception) {}
    }

    // --- Карточки статистики: кольцо + «одометр» цифры ---

    // Тон кольца по заполненности: спокойно → тепло → горячо
    private fun toneFor(percent: Int): Int = when {
        percent < 60 -> R.color.tone_calm
        percent < 85 -> R.color.tone_warm
        else -> R.color.tone_hot
    }

    /**
     * Кольцо доезжает до нового процента своей встроенной анимацией,
     * а цифры — процент и гигабайты — плавным «одометром» через ValueAnimator.
     * Строка «всего» есть только у карточки «Хранилище», поэтому tvTotal nullable.
     */
    private fun animateStats(
        ring: ProgressRing,
        tvPercent: TextView,
        tvUsed: TextView,
        tvTotal: TextView?,
        fromPct: Int,
        toPct: Int,
        fromBytes: Long,
        toBytes: Long,
        totalBytes: Long,
        labelPct: Int? = null
    ) {
        ring.setProgressAnimated(toPct, ContextCompat.getColor(this, toneFor(toPct)))

        // Подпись можно вести по своей цифре: у кэша — честный процент от диска,
        // у хранилища подпись совпадает с кольцом, там labelPct не передаётся
        val shownPct = labelPct ?: toPct
        val pctAnim = ValueAnimator.ofInt(fromPct, shownPct)
        pctAnim.duration = 900
        pctAnim.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            override fun onAnimationUpdate(animation: ValueAnimator) {
                tvPercent.text = "${animation.animatedValue as Int}%"
            }
        })
        pctAnim.start()

        // Гигабайты в строке «использовано»: идём от доли 0..1
        val bytesAnim = ValueAnimator.ofFloat(0f, 1f)
        bytesAnim.duration = 900
        bytesAnim.addUpdateListener(object : ValueAnimator.AnimatorUpdateListener {
            override fun onAnimationUpdate(animation: ValueAnimator) {
                val t = animation.animatedValue as Float
                val bytes = fromBytes + ((toBytes - fromBytes) * t).toLong()
                tvUsed.text = formatGb(bytes)
            }
        })
        bytesAnim.start()

        tvTotal?.text = formatGb(totalBytes)
    }

    private fun updateStorageStats() {
        try {
            val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = stat.blockCountLong * stat.blockSizeLong
            val available = stat.availableBlocksLong * stat.blockSizeLong
            val used = total - available

            val percent = if (total > 0) (used * 100 / total).toInt() else 0
            animateStats(
                ringStorage, tvStoragePercent, tvStorageUsed, tvStorageTotal,
                fromPct = 0, toPct = percent,
                fromBytes = 0L, toBytes = used,
                totalBytes = total
            )
        } catch (_: Exception) {
            // Если диск не читается — просто оставляем прежние значения
        }
    }

    private fun updateCacheStats() {
        try {
            var cacheBytes = 0L
            for (app in userAppsCache) cacheBytes += app.cacheBytes
            for (app in systemAppsCache) cacheBytes += app.cacheBytes

            val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = stat.blockCountLong * stat.blockSizeLong

            // Честный процент в подписи: доля кэша от всего хранилища
            val percent = if (total > 0) (cacheBytes * 100 / total).toInt() else 0

            // Кольцо живёт по своей шкале: при живом кэше всегда видна точка —
            // минимальный хвостик дуги. С 50 МБ до 1 ГБ она равномерно растёт
            // до полного круга, дальше держится полной. Подпись «%» остаётся
            // честной — показывает реальную долю от диска
            val ringPercent = when {
                cacheBytes <= 0L -> 0
                cacheBytes < RING_START_BYTES -> 2
                else -> {
                    val span = RING_FULL_BYTES - RING_START_BYTES
                    ((cacheBytes - RING_START_BYTES) * 100 / span).toInt()
                        .coerceIn(2, 100)
                }
            }

            animateStats(
                ringCache, tvCachePercent, tvCacheUsed, null,
                fromPct = 0, toPct = ringPercent,
                fromBytes = 0L, toBytes = cacheBytes,
                totalBytes = total,
                labelPct = percent
            )
        } catch (_: Exception) {
            // Не удалось прочитать диск — оставляем прежние значения
        }
    }

    // --- Конфетти и достижения ---

    // Полноэкранный салют: слой поверх интерфейса, касания не перехватывает
    private fun showConfetti() {
        val root = window.decorView as ViewGroup
        val view = ConfettiView(this)
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        root.addView(view)
        view.burst()
    }

    private fun onRingTapped(ring: ProgressRing) {
        ringTaps++
        if (ringTaps >= RING_TAPS_FOR_CONFETTI) {
            ringTaps = 0
            showConfetti()
            Toast.makeText(this, "Конфетти! Кэш доволен", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Копим суммарно освобождённый кэш между запусками.
     * Перешли рубеж в 1 ГБ — поздравляем достижением (один раз).
     */
    private fun checkAchievements(freed: Long) {
        if (freed <= 0) return
        val prev = prefs.getLong(KEY_FREED_TOTAL, 0L)
        val now = prev + freed
        prefs.edit().putLong(KEY_FREED_TOTAL, now).apply()
        Logger.log(this, Logger.Level.INFO, "Суммарно освобождено за всё время: ${formatGb(now)}")

        if (prev < ACHIEVEMENT_BYTES && now >= ACHIEVEMENT_BYTES) {
            showConfetti()
            MaterialAlertDialogBuilder(this)
                .setTitle("Достижение открыто!")
                .setMessage("Первый гигабайт освобождён — суммарно вы почистили больше 1 ГБ кэша.")
                .setPositiveButton("Круто", null)
                .show()
            Logger.log(this, Logger.Level.INFO, "Достижение: первый гигабайт")
        }
    }

    private fun formatGb(bytes: Long): String {
        // До гигабайта показываем мегабайты: «0.71 MB» понятнее, чем «0.00 GB».
        // Имя функции оставляем прежним, чтобы не править десяток вызовов по всему файлу
        return if (bytes >= 1073741824L) {
            String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        } else {
            String.format(Locale.US, "%.2f MB", bytes / 1048576.0)
        }
    }

    // --- Реальный замер кэша ---

    /**
     * Текущий (на момент вызова) размер кэша приложения по его UID.
     * Возвращает 0, если замер не удался.
     */
    private fun getRealCacheSize(app: AppInfo): Long {
        return try {
            val ssm = getSystemService(StorageStatsManager::class.java)
            // Если UUID хранилища не сохранился — измеряем основное внутреннее
            val uuid = app.storageUuid ?: StorageManager.UUID_DEFAULT
            val stats = ssm.queryStatsForUid(uuid, app.uid)
            stats.cacheBytes
        } catch (e: Exception) {
            Logger.log(this, Logger.Level.WARN, "Замер не удался для ${app.name}: ${e.message}")
            0L
        }
    }

    // --- Проверки разрешений ---

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun isAccessibilityEnabled(): Boolean {
        val setting = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return setting.contains("$packageName/${ClearCacheAccessibilityService::class.java.name}")
    }

    // --- Анимация точек при сканировании ---

    private fun startScanDots() {
        stopScanDots()
        val status = findViewById<TextView>(R.id.tv_status)
        // Во время скана вторая строка не нужна — прячем, чтобы не висела под точками
        tvStatusSub.visibility = View.GONE

        // Текст никогда не меняется: «Сканирую...» из 10 символов.
        // Точки не добавляются и не убираются — они становятся прозрачными.
        // Длина строки постоянна, поэтому слово стоит на месте и не прыгает
        val color = status.currentTextColor
        scanDotsCount = 0
        val r = object : Runnable {
            override fun run() {
                // Четыре шага: все точки прозрачны → видна одна → две → три → снова все прозрачны
                scanDotsCount = (scanDotsCount + 1) % 4
                val sb = SpannableString("Сканирую...")
                for (i in 8..10) { // позиции трёх точек: «Сканирую» — 0..7, точки — 8..10
                    val visible = (i - 8) < scanDotsCount
                    sb.setSpan(
                        ForegroundColorSpan(if (visible) color else 0x00000000),
                        i, i + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                status.text = sb
                handler.postDelayed(this, 400)
            }
        }
        scanDotsRunnable = r
        handler.post(r)
    }

    private fun stopScanDots() {
        scanDotsRunnable?.let { handler.removeCallbacks(it) }
        scanDotsRunnable = null
    }

    // Гасим волны на обеих кнопках: скан закончился
    private fun stopScanShimmer() {
        shimmerUser.stop()
        shimmerSystem.stop()
    }

    // --- Шиммер на кнопках ---

    /**
     * Оборачивает кнопку в контейнер и пускает по ней полоску света.
     * Полоска не перехватывает касания — клики проходят к кнопке.
     * Если autoStart = false, волна создаётся, но ждёт вызова start()
     * вручную — так живут кнопки скана во время своего скана.
     * Возвращает обработчик волны, чтобы запускать её по кнопке выборочно.
     */
    private fun addShimmer(button: View, autoStart: Boolean = true): ShimmerHandle {
        val parent = button.parent as? ViewGroup ?: return ShimmerHandle()
        val oldParams = button.layoutParams
        val index = parent.indexOfChild(button)

        val holder = FrameLayout(this)
        parent.removeView(button)
        parent.addView(holder, index, oldParams)
        button.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        holder.addView(button)

        // Полоска света: мягкая по краям, шириной 90dp.
        // Высоту задаём явную, а не MATCH_PARENT: внутри обёртки с wrap_content
        // MATCH_PARENT раздулся бы до высоты всего экрана и унёс кнопку
        // «Очистить» за нижний край
        val bar = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                (90 * resources.displayMetrics.density).toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0x00FFFFFF, 0x4DFFFFFF, 0x00FFFFFF)
            )
        }
        holder.addView(bar)

        // После первого замера подгоняем высоту полоски под высоту кнопки
        holder.post {
            bar.layoutParams = (bar.layoutParams as FrameLayout.LayoutParams).apply {
                height = maxOf(button.height, 1)
            }
        }

        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                if (holder.width == 0) return@addUpdateListener

                // Первые 35% длительности — свет идёт слева направо, остальное — пауза
                bar.translationX = when {
                    f < 0.35f -> (f / 0.35f) * (holder.width + bar.layoutParams.width) - bar.layoutParams.width
                    else -> holder.width.toFloat()
                }
                // Плавное появление и растворение на ходу
                bar.alpha = when {
                    f < 0.05f -> f / 0.05f
                    f < 0.30f -> 1f
                    f < 0.35f -> 1f - (f - 0.30f) / 0.05f
                    else -> 0f
                }
            }
        }
        shimmerAnimators.add(animator)

        val handle = ShimmerHandle()
        if (autoStart) {
            animator.start()
        } else {
            // Волна ждёт своего часа: запомним всё нужное и погасим полоску
            handle.animator = animator
            handle.bar = bar
            bar.alpha = 0f
        }
        return handle
    }

    // --- Скан ---

    /**
     * Скан приложений. Тяжёлая часть — перебор приложений и замеры кэша —
     * выполняется в фоновом потоке, поэтому интерфейс не замирает.
     * Когда данные готовы, они применяются в UI-потоке,
     * после чего вызывается колбэк onDone (если передан).
     *
     * kind — что сканировать:
     *   USER   — только установленные пользователем (плюс обновлённые системные:
     *            Chrome и другие, пришедшие апдейтом из Play, считаем установленными);
     *   SYSTEM — только заводские системные без апдейтов;
     *   ALL    — все подряд (автоочистка с плитки и перескан после очистки).
     */
    private fun scanApps(kind: ScanKind = ScanKind.ALL, onDone: (() -> Unit)? = null) {
        if (!hasUsageAccess()) {
            Logger.log(this, Logger.Level.WARN, "Скан отменён: нет доступа к данным об использовании")
            setStatus("Включите «Доступ к данным об использовании»")
            Toast.makeText(this, "Разрешите приложению доступ к данным об использовании", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            return
        }

        if (ScanMemory.scanInProgress) return
        ScanMemory.scanInProgress = true

        // Волна бежит только по кнопке, чей скан запущен
        when (kind) {
            ScanKind.USER -> shimmerUser.start()
            ScanKind.SYSTEM -> shimmerSystem.start()
            ScanKind.ALL -> {
                shimmerUser.start()
                shimmerSystem.start()
            }
        }

        // Диск оживает только на время скана
        iconDisk.startStepping()

        // Живой статус: точки загораются в фиксированных позициях, пока идёт скан
        startScanDots()
        Logger.log(this, Logger.Level.INFO, "=== Скан ===")

        val kindLabel = when (kind) {
            ScanKind.USER -> "установленные"
            ScanKind.SYSTEM -> "системные"
            ScanKind.ALL -> "все"
        }
        Logger.log(this, Logger.Level.INFO, "Скан начат ($kindLabel, фоновый поток)")

        // Эти пакеты всегда считаем «установленными», даже если они системные:
        // кэш браузера и фото — самый частый и самый интересный для пользователя
        val forceUserPackages = setOf(
            "com.android.chrome",              // Chrome
            "com.google.android.apps.photos",  // Google Фото
            "com.google.android.youtube"       // YouTube
        )

        // Вся тяжёлая работа — в фоновом потоке: перебор приложений и замеры кэша
        Thread {
            val freshUser = mutableListOf<AppInfo>()
            val freshSystem = mutableListOf<AppInfo>()

            try {
                val pm = packageManager

                // Фильтр по типу скана: при узком скане вторая половина списка
                // не попадает в цикл — замеры кэша по ней не тратятся
                val installed = pm.getInstalledApplications(0).filter { info ->
                    when (kind) {
                        ScanKind.ALL -> true
                        ScanKind.USER -> {
                            val sys = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
                            val upd = info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
                            !sys || upd || forceUserPackages.contains(info.packageName)
                        }
                        ScanKind.SYSTEM -> {
                            val sys = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
                            val upd = info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
                            sys && !upd && !forceUserPackages.contains(info.packageName)
                        }
                    }
                }

                for (info in installed) {
                    val name = try { pm.getApplicationLabel(info).toString() } catch (_: Exception) { info.packageName }
                    val icon = try { pm.getApplicationIcon(info) } catch (_: Exception) { null }

                    val cache = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        try {
                            val ssm = getSystemService(StorageStatsManager::class.java)
                            val stats = ssm.queryStatsForUid(info.storageUuid, info.uid)
                            stats.cacheBytes
                        } catch (_: Exception) { 0L }
                    } else 0L

                    // Фильтр: пропускаем приложения, у которых кэш меньше 1 МБ
                    if (cache < MIN_CACHE_BYTES) {
                        continue
                    }

                    // Запоминаем uid и хранилище — по ним будем делать повторный замер после очистки
                    val item = AppInfo(
                        name, info.packageName, cache,
                        icon = icon,
                        uid = info.uid,
                        storageUuid = info.storageUuid
                    )

                    if (forceUserPackages.contains(info.packageName)) {
                        freshUser.add(item)
                        continue
                    }

                    if (info.flags and ApplicationInfo.FLAG_SYSTEM == 0) {
                        freshUser.add(item)
                    } else {
                        freshSystem.add(item)
                    }
                }

                freshUser.sortByDescending { it.cacheBytes }
                freshSystem.sortByDescending { it.cacheBytes }
            } catch (e: Exception) {
                Logger.log(this, Logger.Level.ERROR, "Скан упал: ${e.message}")
            }

            // Результат готов: сначала кладём его в память вне активити.
            // Если экран пересоздался посреди скана (смена темы) — данные
            // не пропадут, новая активити заберёт их по флагу pendingShow
            synchronized(ScanMemory) {
                ScanMemory.userApps = freshUser
                ScanMemory.systemApps = freshSystem
                ScanMemory.showUser = showUser
                ScanMemory.showSystem = showSystem
                ScanMemory.hasData = true
                ScanMemory.pendingShow = true
            }

            // Результаты применяем в UI-потоке: интерфейс обновится мгновенно,
            // как только данные готовы — без заморозки
            runOnUiThread {
                ScanMemory.scanInProgress = false
                if (isDestroyed) {
                    // Экран мёртв — данные уже лежат в ScanMemory с флагом
                    // pendingShow, их подберёт пересозданная активити
                    return@runOnUiThread
                }
                ScanMemory.pendingShow = false

                // Точки остановлены — дальше пишет финальный статус
                stopScanDots()

                // Скан завершён — волны гаснут, диск перестаёт крутиться
                stopScanShimmer()
                iconDisk.stopStepping()

                // Каждая куча обновляется только своим сканом:
                // чужая обнуляется, чтобы список всегда соответствовал
                // последней нажатой кнопке
                userAppsCache.clear()
                if (kind != ScanKind.SYSTEM) userAppsCache.addAll(freshUser)

                systemAppsCache.clear()
                if (kind != ScanKind.USER) systemAppsCache.addAll(freshSystem)

                clearList = userAppsCache + systemAppsCache

                refreshDisplay()
                runListAnimation()
                updateStorageStats()
                updateCacheStats()

                // Дневной снимок для недельного графика в «Статистике»
                StatsStore.recordSnapshot(this, clearList.filter { it.cacheBytes > 0 })

                val withCache = clearList.size
                val totalCacheBytes = clearList.sumOf { it.cacheBytes }

                // Точка на иконке: кэш выше порога — показалась, ниже — снята
                BadgeHelper.update(this, totalCacheBytes)

                val sub = when (kind) {
                    ScanKind.USER -> "(установленных ${userAppsCache.size})"
                    ScanKind.SYSTEM -> "(системных ${systemAppsCache.size})"
                    ScanKind.ALL -> "(установленных ${userAppsCache.size}, системных ${systemAppsCache.size})"
                }
                setStatus("Приложений с кэшем: $withCache", sub)

                // Сводка после скана живёт несколько секунд и растворяется
                startStatusTimeout(SCAN_STATUS_TIMEOUT_MS)

                Logger.log(
                    this,
                    Logger.Level.INFO,
                    "Скан завершён ($kindLabel): найдено $withCache, суммарный кэш ${formatGb(totalCacheBytes)}"
                )

                // Колбэк для тех, кто ждал окончания скана (например, автоочистка с плитки)
                onDone?.invoke()
            }
        }.start()
    }

    // Каскадное появление списка после каждого скана
    private fun runListAnimation() {
        try {
            recycler.layoutAnimation =
                AnimationUtils.loadLayoutAnimation(this, R.anim.list_appear)
            recycler.scheduleLayoutAnimation()
        } catch (_: Exception) {
            // Анимация не критична: если что-то не так, список просто появится без неё
        }
    }

    private fun refreshDisplay() {
        apps.clear()

        // Пустую половину не показываем: после узкого скана заголовок с нулём
        // выглядел бы как ошибка
        if (userAppsCache.isNotEmpty()) {
            apps.add(
                AppInfo(
                    if (showUser) "Установленные (${userAppsCache.size})  ▾" else "Установленные (${userAppsCache.size})  ▸",
                    "", 0, isHeader = true
                )
            )
            if (showUser) apps.addAll(userAppsCache)
        }

        if (systemAppsCache.isNotEmpty()) {
            apps.add(
                AppInfo(
                    if (showSystem) "Системные (${systemAppsCache.size})  ▾" else "Системные (${systemAppsCache.size})  ▸",
                    "", 0, isHeader = true
                )
            )
            if (showSystem) apps.addAll(systemAppsCache)
        }

        adapter.notifyDataSetChanged()
        onSelectionChanged()
    }

    private fun onSelectionChanged() {
        // Снимаем слушателя, чтобы программная смена состояния не вызвала toggleAll по кругу
        checkBoxSelectAll.setOnCheckedChangeListener(null)
        checkBoxSelectAll.isChecked = adapter.allSelected

        val count = adapter.selectedCount
        val selectedBytes = adapter.getSelectedApps().sumOf { it.cacheBytes }

        // Пока ничего не выбрано — только счётчик без нулей.
        // Выбрали хоть одно приложение — появилась и сумма
        selectedCount.text = if (count > 0) {
            "$count из ${apps.count { !it.isHeader }} · ${formatGb(selectedBytes)}"
        } else {
            "$count из ${apps.count { !it.isHeader }}"
        }

        checkBoxSelectAll.setOnCheckedChangeListener { _, _ ->
            adapter.toggleAll()
        }
    }

    // --- Очистка ---

    private fun startClearing() {
        if (!isAccessibilityEnabled()) {
            Logger.log(this, Logger.Level.WARN, "Очистка отменена: нет службы доступности")
            // Пункт ⋮ появляется только после запрета на экране доступности.
            // Открываем его: тап по службе → запрет → назад → страница с ⋮
            if (Build.VERSION.SDK_INT >= 33 && isSideloaded()) {
                pendingRestrictedUnlock = true
                Toast.makeText(
                    this,
                    "Тапни по CacheWidget в списке — появится запрет. Потом нажми «Назад»",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                setStatus("Включите службу специальных возможностей")
                Toast.makeText(this, "Сначала включите службу в настройках", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            return
        }

        // Чистим только то, что отмечено галочками
        val selected = adapter.getSelectedApps()
        if (selected.isEmpty()) {
            Logger.log(this, Logger.Level.WARN, "Очистка отменена: не выбрано ни одного приложения")
            setStatus("Выберите приложения галочками")
            Toast.makeText(this, "Отметьте хотя бы одно приложение", Toast.LENGTH_SHORT).show()
            return
        }

        // Из выбранного чистим только то, у чего кэш реально есть
        clearList = selected.filter { it.cacheBytes > 0 }
        if (clearList.isEmpty()) {
            Logger.log(this, Logger.Level.WARN, "Очистка отменена: у выбранных нет кэша")
            setStatus("У выбранных приложений нет кэша")
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Logger.log(this, Logger.Level.WARN, "Очистка отложена: нет разрешения поверх окон")
            pendingClear = true
            setStatus("Дайте разрешение «Поверх других окон» и вернитесь")
            Toast.makeText(this, "Включите тумблер и нажмите «Назад» — очистка начнётся сама", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        doStartClearing()
    }

    private fun doStartClearing() {
        // Автоматическая очистка не должна работать вместе с ручным режимом
        ClearCacheAccessibilityService.manualMode = false
        prefs.edit().putBoolean(KEY_MANUAL, false).apply()

        clearIndex = 0
        token = 0
        advancedToken = -1
        freedTotal = 0

        // Тикающий счётчик стартует с нуля
        shownFreed = 0
        freedTicker?.cancel()

        ClearCacheAccessibilityService.isRunning = true

        val totalBytes = clearList.sumOf { it.cacheBytes }
        Logger.log(this, Logger.Level.INFO, "=== Очистка ===")
        Logger.log(
            this,
            Logger.Level.INFO,
            "Очистка начата: ${clearList.size} приложений, примерно ${formatGb(totalBytes)} кэша"
        )

        // Корзина открывает крышку: во время очистки анимируется только она.
        // Диск на всякий случай останавливаем — он здесь ни при чём
        iconDisk.stopStepping()
        iconTrash.reset()
        iconTrash.openLid()

        showOverlay()
        updateOverlayText("Чищу 1 из ${clearList.size}: ${clearList[0].name}")
        openNextApp()
    }

    private fun stopClearing(silent: Boolean = false) {
        val wasRunning = ClearCacheAccessibilityService.isRunning
        handler.removeCallbacksAndMessages(null)
        token++
        ClearCacheAccessibilityService.isRunning = false
        ClearCacheAccessibilityService.currentTask = null
        pendingClear = false
        permissionGuideActive = false

        // Останавливаем тикающий счётчик
        freedTicker?.cancel()

        hideOverlay()

        // Корзина и диск возвращаются в исходное состояние
        iconTrash.reset()
        iconDisk.stopStepping()

        if (!silent && wasRunning) {
            // Логируем остановку только если очистка действительно шла:
            // повторные вызовы после завершения больше не шумят в журнале
            Logger.log(this, Logger.Level.WARN, "Очистка остановлена пользователем")
            if (freedTotal > 0) {
                Logger.log(this, Logger.Level.INFO, "До остановки успели освободить: ${formatGb(freedTotal)}")
            }
            setStatus("Очистка остановлена")
            Toast.makeText(this, "Очистка остановлена", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOverlay() {
        if (overlayView != null) return

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.CENTER

        // Полоса прогресса
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(96, 0, 96, 0) }
            max = 100
            progress = 0
        }

        // Текст текущего приложения
        val progressText = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setPadding(0, 40, 0, 0)
        }

        // Счётчик «Готово: X из Y» + сколько уже освободили
        val progressInfo = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            alpha = 0.7f
            setPadding(0, 16, 0, 0)
        }

        val stopButton = Button(this).apply {
            text = "Стоп"
            setOnClickListener { stopClearing() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 64, 0, 0) }
        }

        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.overlay_bg))
            addView(progressBar)
            addView(progressText)
            addView(progressInfo)
            addView(stopButton)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            // Плавное появление всей панели
            alpha = 0f
            animate()
                .alpha(1f)
                .setDuration(350)
                .start()
        }
        overlayText = progressText
        overlayProgressBar = progressBar
        overlayProgressText = progressInfo
        overlayStopButton = stopButton

        // Пульсация кнопки «Стоп»: мягко дышит, чтобы её было заметно
        stopPulse = ObjectAnimator.ofFloat(stopButton, android.view.View.ALPHA, 1f, 0.45f).apply {
            duration = 900
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }

        try {
            windowManager.addView(overlayView, params)
        } catch (e: Exception) {
            stopPulse?.cancel()
            stopPulse = null
            Logger.log(this, Logger.Level.ERROR, "Ошибка показа шторки: ${e.message}")
            overlayView = null
            overlayText = null
            overlayProgressBar = null
            overlayProgressText = null
            overlayStopButton = null
            Toast.makeText(this, "Не удалось показать шторку: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateOverlayText(message: String) {
        overlayText?.text = message

        // Мягкое «мигание» текста при смене приложения
        overlayText?.let { tv ->
            tv.alpha = 0.2f
            tv.animate().alpha(1f).setDuration(250).start()
        }

        updateOverlayFreedText()
    }

    // Строка «Готово: X из Y · Освобождено: …» — из текущего показанного значения
    private fun updateOverlayFreedText() {
        if (clearList.isEmpty()) return
        val done = clearIndex.coerceAtLeast(0)
        val percent = done * 100 / clearList.size
        overlayProgressBar?.progress = percent
        iconTrash.setFill(percent / 100f)
        overlayProgressText?.text =
            "Готово: $done из ${clearList.size} ($percent%) · Освобождено: ${formatGb(shownFreed)}"
    }

    // Плавно докручиваем показанную цифру до актуального freedTotal
    private fun animateFreedTicker() {
        freedTicker?.cancel()
        val from = shownFreed
        val to = freedTotal
        if (from == to) {
            updateOverlayFreedText()
            return
        }
        freedTicker = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                shownFreed = from + ((to - from) * t).toLong()
                updateOverlayFreedText()
            }
            start()
        }
    }

    private fun hideOverlay() {
        stopPulse?.cancel()
        stopPulse = null

        // Останавливаем тикающий счётчик
        freedTicker?.cancel()
        freedTicker = null

        val view = overlayView
        if (view != null) {
            // Плавное затухание перед удалением
            view.animate()
                .alpha(0f)
                .setDuration(150)
                .withEndAction {
                    try { windowManager.removeView(view) } catch (_: Exception) {}
                }
                .start()
        }
        overlayView = null
        overlayText = null
        overlayProgressBar = null
        overlayProgressText = null
        overlayStopButton = null
    }

    private fun openNextApp() {
        token++
        val current = token
        val app = clearList[clearIndex]
        ClearCacheAccessibilityService.currentTask = "storage"
        Logger.log(this, Logger.Level.INFO, "Открываю ${app.name} (${app.packageName})")

        // Таймер-страховка: если сервис не сработал за 5 секунд — переходим дальше
        handler.postDelayed({
            if (current == token && current != advancedToken) advance()
        }, 5000)

        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${app.packageName}"))
        startActivity(intent)
    }

    /**
     * Сервис сообщил, что приложение обработано.
     * Делаем паузу MEASURE_DELAY_MS, чтобы система обновила статистику,
     * и только потом замеряем кэш и считаем разницу.
     */
    private fun advance() {
        if (!ClearCacheAccessibilityService.isRunning) return
        if (token == advancedToken) return
        advancedToken = token

        val current = token
        handler.postDelayed({ finishCurrentApp(current) }, MEASURE_DELAY_MS)
    }

    private fun finishCurrentApp(currentToken: Int) {
        if (currentToken != token) return
        if (!ClearCacheAccessibilityService.isRunning) return

        // Замер после очистки и подсчёт реальной разницы
        if (clearIndex < clearList.size) {
            val processed = clearList[clearIndex]
            val after = getRealCacheSize(processed)
            val freed = (processed.cacheBytes - after).coerceAtLeast(0)
            freedTotal += freed

            // Цифра «Освобождено» плавно догоняет реальное значение
            animateFreedTicker()

            // Запоминаем свежий размер кэша прямо в объекте списка:
            // цифры на экране обновятся мгновенно, без ожидания пересчёта системы
            processed.cacheBytes = after

            checkAchievements(freed)

            Logger.log(
                this,
                Logger.Level.INFO,
                "Обработано: ${processed.name} | Было: ${formatGb(after + freed)} | Стало: ${formatGb(after)} | Освобождено: ${formatGb(freed)}"
            )
        }

        clearIndex++

        if (clearIndex >= clearList.size) {
            val cleaned = clearList.size
            stopClearing(silent = true)

            Logger.log(this, Logger.Level.INFO, "=== Очистка завершена ===")
            Logger.log(
                this,
                Logger.Level.INFO,
                "Сводка: обработано $cleaned приложений, реально освобождено ${formatGb(freedTotal)}"
            )

            setStatus(
                "Готово!",
                "Очищено приложений: $cleaned · Освобождено: ${formatGb(freedTotal)}"
            )
            // «Готово!» тоже живёт несколько секунд и растворяется
            startStatusTimeout(DONE_STATUS_TIMEOUT_MS)

            // Кольца делают «выдох» — отклик на завершённую уборку
            ringCache.breathe()
            ringStorage.breathe()

            // Корзина закрывает крышку и остаётся пустой, диск остаётся на месте
            iconTrash.closeAndEmpty()
            iconDisk.stopStepping()

            // Мгновенный результат: список и кольца уже знают свежие замеры,
            // сделанные по ходу очистки. Никакого ожидания пересчёта
            refreshDisplay()
            updateCacheStats()

            // Кэш почищен — снимаем точку по актуальным замерам
            BadgeHelper.update(this, clearList.sumOf { it.cacheBytes })

            // Очистка завершена — галочки больше не нужны: у обработанных
            // приложений кэш пуст. Сброс обновит и счётчик «X из Y»
            adapter.clearSelection()

            // Полный перескан уходим в тихий фон: система к этому времени
            // закончит пересчёт хранилища, и замеры пройдут быстро
            handler.postDelayed({
                if (!isDestroyed) scanApps()
            }, 60000)
        } else {
            Logger.log(this, Logger.Level.INFO, "Переход к ${clearList[clearIndex].name} (${clearIndex + 1}/${clearList.size})")
            updateOverlayText("Чищу ${clearIndex + 1} из ${clearList.size}: ${clearList[clearIndex].name}")
            openNextApp()
        }
    }
}
