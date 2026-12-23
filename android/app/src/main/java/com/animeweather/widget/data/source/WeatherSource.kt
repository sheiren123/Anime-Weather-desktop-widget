package com.animeweather.widget.data.source

import android.content.Context
import com.animeweather.widget.data.WeatherState

/**
 * 天气数据源统一接口。集中封装，便于替换。
 *
 * 约定：
 * - 成功：返回归一化 [com.animeweather.widget.data.WeatherCode] 组成的 [WeatherState]（source 标明真实来源）；
 * - 失败：抛出异常（IOException / 解析异常等），由 WeatherRepository 决定降级或保留旧缓存。
 *
 * 第二轮将在此包下新增 XiaomiWeatherSource（weatherapi.market.xiaomi.com wtr-v3）与
 * OpenMeteoSource（降级源），第一轮只有 FakeWeatherSource。
 */
interface WeatherSource {
    suspend fun fetch(context: Context): WeatherState
}
