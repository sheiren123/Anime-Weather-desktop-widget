package com.animeweather.widget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import com.animeweather.widget.data.WeatherRepository
import com.animeweather.widget.mapping.Expression
import com.animeweather.widget.refresh.RefreshScheduler
import com.animeweather.widget.ui.ConfigActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 小组件提供者与 Glance AppWidget 定义。
 * 尺寸策略：2×2 与 4×2 拆成两个独立 Provider（分别声明在 Manifest / res/xml），
 * 桌面添加时直接出现两个尺寸入口，避免依赖自适应布局 API。
 *
 * 两套 Provider 共用同一份缓存与同一套渲染（WidgetRenderer），只是 wide 标志不同。
 */

private const val TAG = "WeatherWidget"

/** 2×2 小组件。 */
class CompactWeatherWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // 只读缓存渲染：fetch 由 RefreshWorker / 配置页负责，避免在渲染期间发请求
        val state = withContext(Dispatchers.IO) { WeatherRepository.cached(context) }
        provideContent { WeatherWidgetContent(state = state, wide = false) }
    }
}

/** 4×2 小组件（透明底：左侧大人像 + 右侧“天气 温度”胶囊）。 */
class WideWeatherWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = withContext(Dispatchers.IO) { WeatherRepository.cached(context) }
        provideContent { WeatherWidgetContent(state = state, wide = true) }
    }
}

/** 2×2 Provider。 */
class WeatherWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CompactWeatherWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        ensureFirstRefresh(context)
    }
}

/** 4×2 Provider。 */
class WideWeatherWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WideWeatherWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        ensureFirstRefresh(context)
    }
}

/** 小组件上的手动刷新按钮回调：只入队一次刷新任务，画面更新由 RefreshWorker 完成后统一触发。 */
class RefreshActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Log.i(TAG, "收到小组件手动刷新点击，入队一次刷新")
        RefreshScheduler.enqueueNow(context)
    }
}

/**
 * 点击人物后的短暂互动：惊讶(约 0.38 秒) → 开心(约 0.6 秒) → 恢复当前天气表情。
 *
 * 说明：小组件不支持常驻帧动画，这里只做“点一下、动一下”的一次性短反应。
 * Glance 的 ActionCallback 跑在 goAsync 协程里，约 1 秒的 delay + 多次更新是安全的；
 * 连续点击时靠 [WidgetReaction] 的自增代号保证只有最后一次互动生效。
 * 还没有有效天气状态（占位图）时，点击人物改为打开配置页。
 */
class ReactionActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val ctx = context.applicationContext
        val state = withContext(Dispatchers.IO) { WeatherRepository.cached(ctx) }
        if (state == null || state.isPlaceholder) {
            Log.i(TAG, "点击人物：暂无有效天气状态，改为打开配置页")
            ctx.startActivity(
                Intent(ctx, ConfigActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val gen = WidgetReaction.begin(ctx, Expression.SURPRISED)
        updateAllWeatherWidgets(ctx)
        delay(380)
        if (WidgetReaction.setIfCurrent(ctx, gen, Expression.HAPPY)) {
            updateAllWeatherWidgets(ctx)
        }
        delay(620)
        if (WidgetReaction.clearIfCurrent(ctx, gen)) {
            updateAllWeatherWidgets(ctx)
        }
        Log.i(TAG, "点击互动完成：惊讶 → 开心 → 恢复原图")
    }
}

/** 首次添加小组件时缓存为空，主动触发一次刷新，避免长时间停在占位图。 */
private fun ensureFirstRefresh(context: Context) {
    if (WeatherRepository.cached(context) == null) {
        Log.i(TAG, "缓存为空，触发首次刷新")
        RefreshScheduler.enqueueNow(context)
    }
}

/** 刷新全部尺寸的小组件（2×2 与 4×2 都更新）。 */
suspend fun updateAllWeatherWidgets(context: Context) {
    val appContext = context.applicationContext
    val manager = GlanceAppWidgetManager(appContext)
    val widgets: List<Pair<Class<out GlanceAppWidget>, GlanceAppWidget>> = listOf(
        CompactWeatherWidget::class.java to CompactWeatherWidget(),
        WideWeatherWidget::class.java to WideWeatherWidget()
    )
    widgets.forEach { (clazz, widget) ->
        manager.getGlanceIds(clazz).forEach { glanceId ->
            widget.update(appContext, glanceId)
        }
    }
}
