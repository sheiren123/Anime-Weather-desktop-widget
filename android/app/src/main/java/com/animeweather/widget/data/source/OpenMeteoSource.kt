package com.animeweather.widget.data.source

import android.util.Log
import com.animeweather.widget.data.WeatherCode
import com.animeweather.widget.data.WeatherDataSource
import com.animeweather.widget.data.WeatherState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Open-Meteo 降级数据源（无需 API Key）。
 *
 * 端点：GET https://api.open-meteo.com/v1/forecast
 *       ?latitude=..&longitude=..&current=temperature_2m,weather_code,is_day&timezone=auto
 *
 * 署名要求：Open-Meteo 数据采用 CC BY 4.0，应用内小组件/配置页的数据来源标注与 README 均写明
 * “Open-Meteo”。免费额度仅限非商业使用，本项目为个人非商业项目。
 *
 * 只有小米天气接口失败、字段变化或返回异常时，WeatherRepository 才会调用本数据源；
 * 成功时日志与 WeatherState.source 标注为“Open-Meteo 降级”。
 */
class OpenMeteoSource {

    suspend fun fetch(latitude: Double, longitude: Double): WeatherState = withContext(Dispatchers.IO) {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day&timezone=auto",
            latitude, longitude
        )
        val root = WeatherHttp.getJson(url)
        val current = root.optJSONObject("current")
            ?: throw IOException("Open-Meteo 响应缺少 current 字段")
        if (!current.has("weather_code")) throw IOException("Open-Meteo 响应缺少 weather_code 字段")

        val wmo = current.optInt("weather_code", -1)
        val temperature = current.optDouble("temperature_2m", Double.NaN)
            .takeIf { !it.isNaN() }
            ?.roundToInt()
        val isDay = current.optInt("is_day", 1) != 0
        val code = mapWmoCode(wmo, isDay)

        Log.i(TAG, "Open-Meteo 返回：wmo=$wmo isDay=$isDay temp=$temperature → code=${code.name}（降级数据源）")
        WeatherState(
            code = code,
            temperatureC = temperature,
            source = WeatherDataSource.OPEN_METEO,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    companion object {
        private const val TAG = "OpenMeteo"

        /** WMO 天气代码 → 归一化 [WeatherCode]；未识别抛异常。 */
        fun mapWmoCode(code: Int, isDay: Boolean): WeatherCode = when (code) {
            0 -> if (isDay) WeatherCode.SUNNY else WeatherCode.NIGHT
            1, 2, 3, 45, 48 -> WeatherCode.CLOUDY // 晴间多云/多云/阴/雾
            in 51..67, in 80..82 -> WeatherCode.RAINY // 毛毛雨/冻雨/雨/阵雨
            in 71..77, 85, 86 -> WeatherCode.SNOW // 雪/米雪/阵雪
            95, 96, 99 -> WeatherCode.THUNDER // 雷暴/雷暴伴冰雹
            else -> throw IOException("Open-Meteo 未识别的 weather_code=$code")
        }
    }
}
