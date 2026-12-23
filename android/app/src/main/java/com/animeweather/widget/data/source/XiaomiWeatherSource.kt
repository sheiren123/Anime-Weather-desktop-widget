package com.animeweather.widget.data.source

import android.util.Log
import com.animeweather.widget.data.WeatherCode
import com.animeweather.widget.data.WeatherDataSource
import com.animeweather.widget.data.WeatherState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 小米天气接口数据源（非官方、公开但可能随时变化，集中封装在此，便于替换/下线）。
 *
 * 端点：GET https://weatherapi.market.xiaomi.com/wtr-v3/weather/all
 *       ?latitude=..&longitude=..&isLocated=true&days=1&appVersion=1200&alpha=false
 *       &locale=zh_CN&isGlobal=false&appKey=weather20151024&sign=..&romVersion=OS2.0.1.0
 * 说明：
 * - 这是非官方逆向接口，没有稳定性承诺，也没有公开文档；appKey/sign 为公开抓包中的固定值，
 *   不是账号凭证，不涉及用户隐私；接口改版时随时可能失效，失效即自动降级。
 * - 2026-12-23 实测：缺少 locale / isGlobal / appKey / sign 会返回 400（errCode 5）；
 *   返回结构为 current.weather = "1"（字符串代码），current.temperature = {"unit":"℃","value":"4"}。
 * - 仅用于读取当前天气代码与温度，不缓存、不分发小米数据；
 * - 任何失败（网络 / HTTP 非 200 / JSON 缺字段 / 未知天气代码）一律抛异常，
 *   由 WeatherRepository 捕获后自动降级到 Open-Meteo，并在日志中标注“Open-Meteo 降级”。
 * - 不要在此文件写入任何账号、token 或设备标识。
 */
class XiaomiWeatherSource {

    suspend fun fetch(latitude: Double, longitude: Double): WeatherState = withContext(Dispatchers.IO) {
        val url = String.format(
            Locale.US,
            "https://weatherapi.market.xiaomi.com/wtr-v3/weather/all" +
                "?latitude=%.4f&longitude=%.4f&isLocated=true&days=1&appVersion=1200&alpha=false" +
                "&locale=zh_CN&isGlobal=false&appKey=weather20151024" +
                "&sign=zUFJoAR2ZVrVfjd3U1fdLHIh2ko&romVersion=OS2.0.1.0",
            latitude, longitude
        )
        val root = WeatherHttp.getJson(url)

        val current = root.optJSONObject("current")
            ?: root.optJSONObject("data")?.optJSONObject("current")
            ?: throw IOException("小米天气响应缺少 current 字段（接口可能已变更）")

        // 兼容两种已知结构：实测为 current.weather = "1"（字符串）；旧结构为带 code 的对象。
        val weatherField = current.opt("weather")
        val codeRaw: String = when (weatherField) {
            is JSONObject -> weatherField.optString("code", "")
                .ifBlank { weatherField.optString("weatherCode", "") }
            is String -> weatherField
            is Number -> weatherField.toString()
            else -> ""
        }.trim()
        if (codeRaw.isEmpty()) throw IOException("小米天气响应缺少 current.weather（接口可能已变更）")

        val tempRaw: Any? = when {
            current.has("temperature") -> current.opt("temperature")
            weatherField is JSONObject && weatherField.has("temperature") -> weatherField.opt("temperature")
            else -> null
        }
        val temperature = parseTemperature(tempRaw)

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val code = mapXiaomiCode(codeRaw, hour)

        Log.i(
            TAG,
            "小米天气接口返回：rawCode=$codeRaw temp=$temperature hour=$hour → code=${code.name}"
        )
        WeatherState(
            code = code,
            temperatureC = temperature,
            source = WeatherDataSource.XIAOMI,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    private fun parseTemperature(value: Any?): Int? = when (value) {
        null -> null
        is JSONObject -> if (value.has("value")) value.optDouble("value").takeIf { !it.isNaN() }?.roundToInt() else null
        is Number -> value.toDouble().roundToInt()
        is String -> value.toDoubleOrNull()?.roundToInt()
        else -> null
    }

    companion object {
        private const val TAG = "XiaomiWeather"

        /**
         * 小米/中国天气网天气代码 → 归一化 [WeatherCode]。
         * 未识别的代码直接抛异常，触发降级到 Open-Meteo（避免误映射成错误表情）。
         */
        fun mapXiaomiCode(rawCode: String, hourOfDay: Int): WeatherCode {
            val n = rawCode.toIntOrNull()
                ?: throw IOException("小米天气代码非数字：$rawCode")

            // 时区简化：使用设备本地小时判断“晴夜”。第二轮只做粗略日夜切换，不引入时区库。
            val isNight = hourOfDay >= 19 || hourOfDay < 6
            return when (n) {
                0 -> if (isNight) WeatherCode.NIGHT else WeatherCode.SUNNY
                1, 2, 18, 32, 49, 53, 54, 55, 56, 57 -> WeatherCode.CLOUDY // 多云/阴/雾/霾
                3 -> WeatherCode.RAINY                                         // 阵雨
                4, 5 -> WeatherCode.THUNDER                                    // 雷阵雨 / 雷阵雨伴冰雹
                in 6..12, 19, in 21..25 -> WeatherCode.RAINY                   // 雨夹雪/各级雨/冻雨
                in 13..17, in 26..28 -> WeatherCode.SNOW                       // 各级雪
                20, 29, 30, 31 -> WeatherCode.CLOUDY                           // 沙尘类
                else -> throw IOException("小米天气代码未识别：$n")
            }
        }
    }
}
