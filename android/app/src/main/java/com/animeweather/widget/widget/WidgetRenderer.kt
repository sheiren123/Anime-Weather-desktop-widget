package com.animeweather.widget.widget

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.animeweather.widget.R
import com.animeweather.widget.data.WeatherState
import com.animeweather.widget.mapping.ExpressionMapper
import com.animeweather.widget.ui.ConfigActivity

/**
 * 小组件渲染层（透明贴纸风格）。
 *
 * 视觉约定（按用户 2026-12-23 的要求改版）：
 * - 根布局透明、无卡片底色：人物贴纸直接浮在壁纸上，表情图 fillMaxSize + ContentScale.Fit，不裁剪、尽量占满格子；
 * - 文字只保留“天气 + 温度”两项，不再显示心情名、来源、更新时间；
 * - 底部/右侧用一块半透明深色圆角胶囊承载“天气 温度 + ↻”，保证任意壁纸上都能看清；
 * - 点击人物：触发一次短暂互动（惊讶 → 开心 → 恢复，见 ReactionActionCallback）；
 *   点击文字：打开配置页；点击“↻”：手动刷新；
 * - state == null：占位图 + “点此刷新”；state.message 非空：占位图 + 文案（如“请授予位置权限”）。
 */
@Composable
fun WeatherWidgetContent(state: WeatherState?, wide: Boolean) {
    val context = LocalContext.current
    // 点击互动期间的临时表情（ReactionActionCallback 写入，约 1 秒后清除；4 秒自动过期兜底）
    val reaction = WidgetReaction.current(context)
    val drawable = when {
        state == null -> R.drawable.ic_expr_placeholder
        reaction != null -> ExpressionMapper.drawableOf(reaction)
        else -> ExpressionMapper.drawableOf(state.code)
    }

    val chip = ColorProvider(Color(0xCC10303A))
    val onChip = ColorProvider(Color(0xFFF2FBFC))
    val accent = ColorProvider(Color(0xFF8FE7F2))

    val openApp = actionStartActivity(Intent(context, ConfigActivity::class.java))
    val refresh = actionRunCallback<RefreshActionCallback>()
    val react = actionRunCallback<ReactionActionCallback>()

    if (wide) {
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(drawable),
                contentDescription = description(state),
                modifier = GlanceModifier.size(128.dp).clickable(react),
                contentScale = ContentScale.Fit
            )
            Spacer(GlanceModifier.width(10.dp))
            Column(
                modifier = GlanceModifier.fillMaxWidth()
                    .background(chip)
                    .cornerRadius(20.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = weatherTempText(state),
                    style = TextStyle(color = onChip, fontSize = 24.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    modifier = GlanceModifier.clickable(openApp)
                )
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    text = "↻ 刷新",
                    style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    modifier = GlanceModifier.clickable(refresh)
                )
            }
        }
    } else {
        Box(
            modifier = GlanceModifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Image(
                provider = ImageProvider(drawable),
                contentDescription = description(state),
                modifier = GlanceModifier.fillMaxSize().clickable(react),
                contentScale = ContentScale.Fit
            )
            Row(
                modifier = GlanceModifier.padding(bottom = 3.dp)
                    .background(chip)
                    .cornerRadius(14.dp)
                    .padding(horizontal = 9.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = weatherTempText(state),
                    style = TextStyle(color = onChip, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    modifier = GlanceModifier.clickable(openApp)
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = "↻",
                    style = TextStyle(color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    modifier = GlanceModifier.clickable(refresh)
                )
            }
        }
    }
}

/** 只显示“天气 + 温度”两项；占位/未刷新时显示对应提示。 */
private fun weatherTempText(state: WeatherState?): String = when {
    state == null -> "点此刷新"
    state.message != null -> state.message
    else -> buildString {
        append(state.code.label)
        state.temperatureC?.let { append(" ").append(it).append("°") }
    }
}

/** 无障碍朗读文本（不显示在界面上）。 */
private fun description(state: WeatherState?): String {
    if (state == null) return "角色表情：未刷新"
    state.message?.let { return it }
    return "角色表情：${ExpressionMapper.labelOf(state.code)}，${weatherTempText(state)}"
}
