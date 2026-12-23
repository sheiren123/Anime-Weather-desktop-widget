package com.animeweather.widget.data.source

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 极简 HTTP + JSON 工具：只用标准库 HttpURLConnection / org.json，不引入额外依赖。
 * 超时 8 秒，非 2xx 直接抛 IOException（由上层数据源/Repository 决定降级）。
 */
internal object WeatherHttp {

    fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "AnimeWeatherWidget/0.2 (personal non-commercial; Android)")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IOException("HTTP $code（${body.take(160)}）")
            }
            if (body.isBlank()) throw IOException("响应为空")
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }
}
