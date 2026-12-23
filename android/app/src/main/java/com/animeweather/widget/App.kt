package com.animeweather.widget

import android.app.Application
import android.util.Log
import com.animeweather.widget.refresh.RefreshScheduler

/**
 * 启动时注册 30 分钟周期刷新（幂等）。
 *
 * HyperOS 后台限制提示：
 * 请在 系统设置 → 应用 → 应用管理 → 天气表情小组件 → 省电策略 选择「无限制」，
 * 否则 WorkManager 周期任务会被节流/延迟，桌面表情可能长时间不更新。
 * 小组件上的“↻”可随时手动刷新；刷新失败会保留上一次成功的图片（见 RefreshWorker）。
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "AnimeWeatherWidget 启动：注册周期刷新（每 ${RefreshScheduler.PERIOD_MINUTES} 分钟，期望值）")
        RefreshScheduler.ensurePeriodicScheduled(this)
        Log.i(TAG, "提示：HyperOS 请把 应用信息 → 省电策略 设为「无限制」，否则后台刷新可能延迟")
    }

    companion object {
        const val TAG = "AnimeWeatherWidget"
    }
}
