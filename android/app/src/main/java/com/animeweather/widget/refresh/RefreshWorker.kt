package com.animeweather.widget.refresh

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.animeweather.widget.data.WeatherRepository
import com.animeweather.widget.mapping.ExpressionMapper
import com.animeweather.widget.widget.updateAllWeatherWidgets

/**
 * 刷新任务：拉取天气 → 写入缓存（成功时）→ 刷新所有尺寸的小组件。
 *
 * 第三轮异常策略：
 * - “请授予位置权限”占位状态属于正常返回（不是异常），照常写入缓存并刷新为占位图；
 * - 网络 / 解析 / 定位失败抛异常时：**不写缓存**，小组件继续渲染上一次成功状态对应的图片，
 *   并打印“保留上一次成功画面”的告警日志，返回 Result.retry()（按指数退避重试）。
 * - 该策略保证“不依赖每次刷新必成功”，HyperOS 偶发刷新失败不会把小组件刷成白屏/占位。
 */
class RefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val state = WeatherRepository.fetch(context)
            if (state.message != null) {
                Log.w(TAG, "刷新结果=占位状态「${state.message}」来源=${state.source.displayName}，小组件显示占位图")
            } else {
                Log.i(
                    TAG,
                    "刷新成功：code=${state.code.name}(${state.code.label}) " +
                        "表情=${ExpressionMapper.labelOf(state.code)} 来源=${state.source.displayName}"
                )
            }
            updateAllWeatherWidgets(context)
            Result.success()
        } catch (t: Throwable) {
            val cached = WeatherRepository.cached(context)
            Log.w(
                TAG,
                "刷新失败，保留上一次成功画面：cachedCode=${cached?.code?.name ?: "无"} " +
                    "cachedSource=${cached?.source?.displayName ?: "无"} 原因=${t.message}",
                t
            )
            updateAllWeatherWidgets(context)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "RefreshWorker"
    }
}
