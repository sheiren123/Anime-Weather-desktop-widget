package com.animeweather.widget.data

/**
 * 数据来源标注：日志、小组件、配置页都直接展示 [displayName]，
 * 方便一眼确认当前是“小米天气接口”“Open-Meteo 降级”还是第一轮的“假数据（调试）”。
 */
enum class WeatherDataSource(val displayName: String) {
    FAKE("假数据（调试）"),
    XIAOMI("小米天气接口"),
    OPEN_METEO("Open-Meteo 降级"),
    NONE("未获取")
}

/**
 * 小组件可展示的一次天气状态。
 *
 * @param code 归一化天气代码（UNKNOWN 渲染占位图）
 * @param temperatureC 摄氏温度，未知为 null
 * @param source 数据来源，用于 UI 标注与日志
 * @param updatedAtMillis 成功获取时的时间戳
 * @param message 非空表示占位状态（例如“请授予位置权限”），此时小组件渲染占位图 + 该文案
 */
data class WeatherState(
    val code: WeatherCode,
    val temperatureC: Int?,
    val source: WeatherDataSource,
    val updatedAtMillis: Long,
    val message: String? = null
) {
    val isPlaceholder: Boolean get() = message != null

    companion object {
        /**
         * 占位状态工厂：第二轮定位权限被拒时由 WeatherRepository 调用。
         * 第一轮不会用到，但提前固定签名，避免第二轮改渲染层。
         */
        fun placeholder(message: String, nowMillis: Long = System.currentTimeMillis()): WeatherState =
            WeatherState(
                code = WeatherCode.UNKNOWN,
                temperatureC = null,
                source = WeatherDataSource.NONE,
                updatedAtMillis = nowMillis,
                message = message
            )
    }
}
