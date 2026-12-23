package com.animeweather.widget.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.animeweather.widget.data.source.FakeWeatherSource
import com.animeweather.widget.data.source.LocationProvider
import com.animeweather.widget.data.source.OpenMeteoSource
import com.animeweather.widget.data.source.XiaomiWeatherSource
import com.animeweather.widget.mapping.ExpressionMapper
import java.io.IOException

/**
 * 天气数据唯一入口：小组件、RefreshWorker、配置页都只通过这里拿数据。
 *
 * ===== 数据源路由（第二轮已接入） =====
 * 1. 调试假数据模式开启时（配置页“调试模式”开关或直接点假数据按钮）：只用 FakeWeatherSource，
 *    来源标注“假数据（调试）”，用于验证 天气代码 → 表情图 映射，不联网、不定位。
 * 2. 否则走真实链路：
 *    a) 没有定位权限 → 写入占位状态 [WeatherState.placeholder]("请授予位置权限")，小组件显示占位图，不崩溃；
 *    b) 通过 [LocationProvider] 取经纬度（定位失败按异常处理）；
 *    c) 先调小米天气接口 wtr-v3（非官方，集中在 [XiaomiWeatherSource]，便于替换）；
 *       成功：来源=WeatherDataSource.XIAOMI（“小米天气接口”）；
 *    d) 小米接口任何异常（网络 / 字段变化 / 未知代码）→ 自动降级 [OpenMeteoSource]（无需 API Key）；
 *       成功：来源=WeatherDataSource.OPEN_METEO（“Open-Meteo 降级”），日志写明降级原因；
 *    e) 两个源都失败 → 抛 IOException，不写缓存（小组件保留上一次成功画面，第三轮已生效）。
 *
 * 日志 TAG=WeatherRepo，可用 `adb logcat -s WeatherRepo XiaomiWeather OpenMeteo LocationProvider RefreshWorker` 观察。
 */
object WeatherRepository {

    private const val TAG = "WeatherRepo"
    private const val PREFS_NAME = "weather_widget_store"
    private const val KEY_CODE = "state_code"
    private const val KEY_TEMP = "state_temp"
    private const val KEY_SOURCE = "state_source"
    private const val KEY_UPDATED_AT = "state_updated_at"
    private const val KEY_MESSAGE = "state_message"
    private const val KEY_DEBUG_FAKE = "debug_fake_mode"

    private val fakeSource = FakeWeatherSource()
    private val xiaomiSource = XiaomiWeatherSource()
    private val openMeteoSource = OpenMeteoSource()

    /**
     * 拉取一次天气并写入缓存。
     * “请授予位置权限”属于可展示的占位状态（写入缓存并返回，不抛异常）；
     * 真正的网络/定位/解析失败会抛异常，缓存保持原样。
     */
    suspend fun fetch(context: Context): WeatherState {
        val appContext = context.applicationContext

        // 1) 调试假数据模式
        if (isDebugFake(appContext)) {
            val state = fakeSource.fetch(appContext)
            save(appContext, state)
            Log.i(TAG, "当前使用【假数据（调试）】：code=${state.code.name}(${state.code.label}) 来源=${state.source.displayName}")
            return state
        }

        // 2a) 定位权限检查 → 拒绝时占位，不崩溃
        if (!LocationProvider.hasPermission(appContext)) {
            val placeholder = WeatherState.placeholder("请授予位置权限")
            save(appContext, placeholder)
            Log.w(TAG, "定位权限未授予：写入占位状态「${placeholder.message}」，小组件显示占位图（不请求网络）")
            return placeholder
        }

        // 2b) 经纬度
        val latLon = try {
            LocationProvider.getLocation(appContext)
        } catch (t: Throwable) {
            Log.w(TAG, "获取定位失败：${t.message}", t)
            throw IOException("获取定位失败：${t.message}", t)
        }
        Log.i(TAG, "已获取经纬度：lat=%.4f lon=%.4f".format(latLon.latitude, latLon.longitude))

        // 2c) 小米天气接口（优先）
        val xiaomiFailReason: String = try {
            val state = xiaomiSource.fetch(latLon.latitude, latLon.longitude)
            save(appContext, state)
            Log.i(
                TAG,
                "数据来源=【小米天气接口】(wtr-v3)：code=${state.code.name}(${state.code.label}) " +
                    "temp=${state.temperatureC ?: "未知"} 表情=${ExpressionMapper.labelOf(state.code)}"
            )
            return state
        } catch (t: Throwable) {
            val reason = t.message ?: t.javaClass.simpleName
            Log.w(TAG, "小米天气接口失败，自动降级 Open-Meteo；失败原因：$reason", t)
            reason
        }

        // 2d) Open-Meteo 降级
        return try {
            val state = openMeteoSource.fetch(latLon.latitude, latLon.longitude)
            save(appContext, state)
            Log.i(
                TAG,
                "数据来源=【Open-Meteo 降级】：code=${state.code.name}(${state.code.label}) " +
                    "temp=${state.temperatureC ?: "未知"}；小米失败原因=$xiaomiFailReason"
            )
            state
        } catch (t: Throwable) {
            Log.e(TAG, "天气获取失败：小米=[$xiaomiFailReason]；Open-Meteo=[${t.message}]", t)
            throw IOException("天气获取失败：小米=[$xiaomiFailReason]；Open-Meteo=[${t.message}]", t)
        }
    }

    /** 第一轮调试入口：切换假数据天气代码，同时开启“调试假数据模式”。 */
    fun setFakeCode(context: Context, code: WeatherCode) {
        val appContext = context.applicationContext
        FakeWeatherSource.setSelected(appContext, code)
        setDebugFake(appContext, true)
        Log.i(TAG, "假数据天气代码已切换为 ${code.name}(${code.label})，调试假数据模式=开")
    }

    /** 是否处于“调试假数据模式”。 */
    fun isDebugFake(context: Context): Boolean = prefs(context).getBoolean(KEY_DEBUG_FAKE, false)

    /** 开关“调试假数据模式”。关闭后下一次 fetch 走真实链路。 */
    fun setDebugFake(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        prefs(appContext).edit().putBoolean(KEY_DEBUG_FAKE, enabled).apply()
        Log.i(TAG, "调试假数据模式=${if (enabled) "开（不联网、不定位）" else "关（走真实天气链路）"}")
    }

    /** 当前选中的假数据代码，用于配置页回显。 */
    fun fakeCode(context: Context): WeatherCode =
        FakeWeatherSource.selected(context.applicationContext)

    /** 最后一次可展示状态；无缓存返回 null（小组件显示占位图）。 */
    fun cached(context: Context): WeatherState? {
        val p = prefs(context)
        val codeName = p.getString(KEY_CODE, null) ?: return null
        val code = runCatching { WeatherCode.valueOf(codeName) }.getOrDefault(WeatherCode.UNKNOWN)
        val sourceName = p.getString(KEY_SOURCE, null) ?: WeatherDataSource.NONE.name
        val source = runCatching { WeatherDataSource.valueOf(sourceName) }.getOrDefault(WeatherDataSource.NONE)
        val temp = p.getInt(KEY_TEMP, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }
        return WeatherState(
            code = code,
            temperatureC = temp,
            source = source,
            updatedAtMillis = p.getLong(KEY_UPDATED_AT, 0L),
            message = p.getString(KEY_MESSAGE, null)
        )
    }

    private fun save(context: Context, state: WeatherState) {
        val editor = prefs(context).edit()
        editor.putString(KEY_CODE, state.code.name)
        editor.putString(KEY_SOURCE, state.source.name)
        editor.putLong(KEY_UPDATED_AT, state.updatedAtMillis)
        if (state.message != null) editor.putString(KEY_MESSAGE, state.message) else editor.remove(KEY_MESSAGE)
        if (state.temperatureC != null) editor.putInt(KEY_TEMP, state.temperatureC) else editor.remove(KEY_TEMP)
        editor.apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
