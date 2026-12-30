package com.example.cachewidget

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Периодически пересчитывает кэш установленных приложений
 * и обновляет точку на иконке: порог 100 МБ — точка есть, ниже — снята.
 */
class PeriodicBadgeWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val total = evaluateInstalledCache(applicationContext)
        BadgeHelper.update(applicationContext, total)
        return Result.success()
    }

    companion object {

        // Как в MainActivity: кэш меньше 1 МБ не учитываем
        private const val MIN_CACHE_BYTES: Long = 1024L * 1024L

        /**
         * Суммарный кэш всех установленных приложений, в байтах.
         * Замер — через StorageStatsManager по UID, как в скане приложения.
         * Без разрешения «Доступ к данным об использовании» вернёт 0 —
         * и точка просто не появится.
         */
        fun evaluateInstalledCache(context: Context): Long {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return 0L
            return try {
                val pm = context.packageManager
                val ssm = context.getSystemService(StorageStatsManager::class.java)
                var total = 0L
                for (info in pm.getInstalledApplications(0)) {
                    val cache = try {
                        ssm.queryStatsForUid(info.storageUuid, info.uid).cacheBytes
                    } catch (_: Exception) { 0L }
                    if (cache >= MIN_CACHE_BYTES) total += cache
                }
                total
            } catch (_: Exception) {
                // Нет разрешения или система не отдала статистику — считаем пусто
                0L
            }
        }

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "cache_badge_check",
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<PeriodicBadgeWorker>(30, TimeUnit.MINUTES).build()
            )
        }
    }
}
