package com.animeweather.widget.data.source

import android.content.Context
import com.animeweather.widget.data.WeatherCode
import com.animeweather.widget.data.WeatherDataSource
import com.animeweather.widget.data.WeatherState

/**
 * 第一轮专用的假数据源：不发起任何网络请求、不读取定位，
 * 直接返回配置页里选中的天气代码，用于跑通“切换天气代码 → 切换角色表情图”。
 */
class FakeWeatherSource : WeatherSource {

    override suspend fun fetch(context: Context): WeatherState {
        val code = selected(context.applicationContext)
        return WeatherState(
            code = code,
            temperatureC = code.sampleTempC,
            source = WeatherDataSource.FAKE,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    companion object {
        private const val PREFS = "fake_weather_source"
        private const val KEY_CODE = "selected_code"

        fun selected(context: Context): WeatherCode {
            val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CODE, null)
            return runCatching { WeatherCode.valueOf(name ?: "") }
                .getOrDefault(WeatherCode.DEFAULT_FAKE)
        }

        fun setSelected(context: Context, code: WeatherCode) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CODE, code.name)
                .apply()
        }
    }
}
