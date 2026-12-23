package com.animeweather.widget.mapping

import androidx.annotation.DrawableRes
import com.animeweather.widget.R
import com.animeweather.widget.data.WeatherCode

/** 角色表情枚举，与图片一一对应。 */
enum class Expression(val label: String) {
    HAPPY("开心"),
    SAD("委屈"),
    CALM("平静"),
    SURPRISED("惊讶"),
    SLEEPY("困倦"),
    SCARED("害怕")
}

/**
 * 天气 → 角色表情图的唯一映射表。
 *
 * 映射依据（已逐张核对用户提供的 6 张图，图片与文字描述一致，无冲突）：
 *   SUNNY   → 开心（双拳举起、张嘴大笑）        → ic_expr_happy
 *   RAINY   → 委屈（含泪、撇嘴、双拳缩在胸前）  → ic_expr_sad
 *   CLOUDY  → 平静（坐姿、微笑、双手放膝前）    → ic_expr_calm
 *   SNOW    → 惊讶（圆眼、O 形嘴、双手举起）    → ic_expr_surprised
 *   NIGHT   → 困倦（半睁眼、打哈欠、揉眼）      → ic_expr_sleepy
 *   THUNDER → 害怕（抱头、冒汗、缩身）          → ic_expr_scared
 *   UNKNOWN / 占位状态 → 占位图 ic_expr_placeholder
 *
 * 图片素材：res/drawable/ic_expr_*.png，由原图（1024×1024 RGB）去除贴纸描边外的棋盘格背景、
 * 清理发丝封闭区域内的残留棋盘格后输出 1024×1024 RGBA 透明贴纸图（水印区域已保护，未删除、未遮挡）。
 */
object ExpressionMapper {

    private val map: Map<WeatherCode, Expression> = mapOf(
        WeatherCode.SUNNY to Expression.HAPPY,
        WeatherCode.RAINY to Expression.SAD,
        WeatherCode.CLOUDY to Expression.CALM,
        WeatherCode.SNOW to Expression.SURPRISED,
        WeatherCode.NIGHT to Expression.SLEEPY,
        WeatherCode.THUNDER to Expression.SCARED
    )

    /** 天气代码 → 表情；UNKNOWN 返回 null（渲染占位图）。 */
    fun expressionOf(code: WeatherCode): Expression? = map[code]

    /** 天气代码 → 图片资源 id。 */
    @DrawableRes
    fun drawableOf(code: WeatherCode): Int =
        expressionOf(code)?.let { drawableOf(it) } ?: R.drawable.ic_expr_placeholder

    /** 表情 → 图片资源 id（点击互动时的临时表情也走这里）。 */
    @DrawableRes
    fun drawableOf(expression: Expression): Int = when (expression) {
        Expression.HAPPY -> R.drawable.ic_expr_happy
        Expression.SAD -> R.drawable.ic_expr_sad
        Expression.CALM -> R.drawable.ic_expr_calm
        Expression.SURPRISED -> R.drawable.ic_expr_surprised
        Expression.SLEEPY -> R.drawable.ic_expr_sleepy
        Expression.SCARED -> R.drawable.ic_expr_scared
    }

    /** 展示用表情名；无映射时返回“未知”。 */
    fun labelOf(code: WeatherCode): String = expressionOf(code)?.label ?: "未知"
}
