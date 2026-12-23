package com.animeweather.widget.data

/**
 * 归一化天气代码：所有数据源（第一轮假数据 / 第二轮 小米天气 wtr-v3 / Open-Meteo 降级）最终都映射到这里。
 * 映射到角色表情见 [com.animeweather.widget.mapping.ExpressionMapper]。
 *
 * [sampleTempC] 仅第一轮假数据使用；第二轮起温度由真实数据源提供。
 */
enum class WeatherCode(val label: String, val sampleTempC: Int) {
    SUNNY("晴", 26),
    CLOUDY("多云", 22),
    RAINY("雨", 18),
    THUNDER("雷阵雨", 20),
    SNOW("雪", -2),
    NIGHT("晴夜", 15),
    UNKNOWN("未知", 20);

    companion object {
        /** 第一轮假数据默认值。 */
        val DEFAULT_FAKE: WeatherCode = SUNNY
    }
}
