package com.animeweather.widget.refresh

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.animeweather.widget.data.WeatherRepository
import com.animeweather.widget.mapping.ExpressionMapper
import com.animeweather.widget.widget.updateAllWeatherWidgets
import java.util.concurrent.TimeUnit

/**
 * 刷新调度入口（第三轮已补全周期调度）。
 *
 * - 周期刷新：WorkManager PeriodicWorkRequest，间隔 30 分钟，唯一任务名；
 * - 手动刷新：enqueueNow() 入队一次性任务，小组件“↻”按钮使用；
 *
 * ！！！HyperOS 适配重要说明！！！
 * HyperOS（含 4.0.x）的省电策略会节流/延迟后台任务，WorkManager 的 30 分钟只是“期望间隔”，
 * 系统可能把执行推迟到更晚甚至合并。用户必须手动放行：
 *   系统设置 → 应用 → 应用管理 → 天气表情小组件 → 省电策略 → 选择「无限制」
 *   （部分 HyperOS 版本路径为：应用信息 → 省电策略 / 省电与电池 → 无限制）
 * 同时建议允许：自启动、后台弹出界面（如系统提供）。
 * 未设置“无限制”时，更新可能延迟数小时；小组件上的“↻”可随时手动刷新。
 * 即使刷新失败，[RefreshWorker] 也会保留上一次成功的图片并记录日志（见 RefreshWorker）。
 */
object RefreshScheduler {

    private const val TAG = "RefreshScheduler"
    private const val MANUAL_WORK_NAME = "weather_manual_refresh"
    private const val PERIODIC_WORK_NAME = "weather_periodic_refresh"

    /** 期望刷新间隔（分钟）。WorkManager 周期任务最小 15 分钟；实际触发受系统节流影响。 */
    const val PERIOD_MINUTES: Long = 30L

    /** 手动刷新：入队一次立即执行的任务。重复点击时替换尚未开始的旧任务。 */
    fun enqueueNow(context: Context) {
        val appContext = context.applicationContext
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(appContext)
            .enqueueUniqueWork(MANUAL_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        Log.i(TAG, "已入队手动刷新任务（一次性）")
    }

    /**
     * 注册 / 更新 30 分钟周期刷新。幂等：重复调用使用 UPDATE 策略，不重置已有周期。
     * 在 App.onCreate 中调用；用户打开过一次应用后即生效。
     */
    fun ensurePeriodicScheduled(context: Context) {
        val appContext = context.applicationContext
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(appContext)
            .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        Log.i(
            TAG,
            "已注册周期刷新：每 $PERIOD_MINUTES 分钟（期望值）。" +
                "HyperOS 会节流后台任务，请到 应用信息 → 省电策略 设为「无限制」，否则更新可能延迟。"
        )
    }
}
