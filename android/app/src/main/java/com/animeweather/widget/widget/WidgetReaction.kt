package com.animeweather.widget.widget

import android.content.Context
import android.content.SharedPreferences
import com.animeweather.widget.mapping.Expression

/**
 * 点击互动用的临时表情覆盖（只存活几十毫秒～约 1 秒）。
 *
 * 小组件不支持常驻帧动画，这里只做“点一下人物 → 短暂换两帧表情 → 自动恢复”。
 * - [begin] 写入首帧并拿到一个自增代号；重复点击会得到新代号，旧协程收尾时 [clearIfCurrent] 失败，不会误清新互动；
 * - [current] 带 4 秒过期保护：万一进程在互动中途被杀，残留的临时表情会自动失效，不会把小组件卡在错误表情上。
 */
object WidgetReaction {

    private const val PREFS = "widget_reaction_store"
    private const val KEY_EXPR = "expr"
    private const val KEY_GEN = "gen"
    private const val KEY_TS = "ts"
    private const val MAX_AGE_MS = 4_000L

    /** 当前应显示的临时表情；没有或已过期返回 null（正常显示天气对应表情）。 */
    fun current(context: Context): Expression? {
        val p = prefs(context)
        val name = p.getString(KEY_EXPR, null) ?: return null
        if (System.currentTimeMillis() - p.getLong(KEY_TS, 0L) > MAX_AGE_MS) return null
        return runCatching { Expression.valueOf(name) }.getOrNull()
    }

    /** 开始一次互动：写入首帧，返回本次互动的代号。 */
    fun begin(context: Context, expression: Expression): Int {
        val p = prefs(context)
        val gen = p.getInt(KEY_GEN, 0) + 1
        p.edit()
            .putInt(KEY_GEN, gen)
            .putString(KEY_EXPR, expression.name)
            .putLong(KEY_TS, System.currentTimeMillis())
            .apply()
        return gen
    }

    /** 仅当本次互动仍是最新一次时切到下一帧。 */
    fun setIfCurrent(context: Context, gen: Int, expression: Expression): Boolean {
        val p = prefs(context)
        if (p.getInt(KEY_GEN, 0) != gen) return false
        p.edit()
            .putString(KEY_EXPR, expression.name)
            .putLong(KEY_TS, System.currentTimeMillis())
            .apply()
        return true
    }

    /** 仅当本次互动仍是最新一次时清除临时表情（恢复原图）。 */
    fun clearIfCurrent(context: Context, gen: Int): Boolean {
        val p = prefs(context)
        if (p.getInt(KEY_GEN, 0) != gen) return false
        p.edit().remove(KEY_EXPR).remove(KEY_TS).apply()
        return true
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
