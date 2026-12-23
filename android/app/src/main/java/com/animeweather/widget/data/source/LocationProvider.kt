package com.animeweather.widget.data.source

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * 定位工具：只获取经纬度，不写死城市名、不做逆地理编码、不上传位置。
 *
 * 权限策略：
 * - 只申请前台定位（ACCESS_FINE_LOCATION / ACCESS_COARSE_LOCATION），由 ConfigActivity 发起；
 * - 用户拒绝时 [hasPermission] 返回 false，WeatherRepository 写入“请授予位置权限”占位状态，不崩溃；
 * - Android 11+ 在后台（WorkManager 周期任务）只拿到前台定位权限时，系统可能拒绝实时定位，
 *   此时退回到 lastKnownLocation；若仍不可用则抛 IOException，由刷新层保留上一次成功画面。
 *   （HyperOS 上如需后台稳定定位，可在系统设置把位置权限改为“始终允许”，详见 README。）
 */
object LocationProvider {

    private const val TAG = "LocationProvider"
    private const val FRESH_MS = 60 * 60 * 1000L
    private const val TIMEOUT_MS = 8_000L

    private val executor = Executors.newSingleThreadExecutor()

    data class LatLon(val latitude: Double, val longitude: Double)

    fun hasPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /** ConfigActivity 动态申请定位权限时使用的权限数组。 */
    fun missingPermissions(): Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    /**
     * 获取当前经纬度。
     * @throws SecurityException 未授予定位权限
     * @throws IOException 定位服务关闭 / 无可用位置 / 定位超时
     */
    @SuppressLint("MissingPermission")
    suspend fun getLocation(context: Context): LatLon = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) throw SecurityException("未授予定位权限")

        val appContext = context.applicationContext
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

        val lastKnown = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
        lastKnown?.let { Log.d(TAG, "lastKnown: provider=${it.provider} age=${System.currentTimeMillis() - it.time}ms") }

        if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < FRESH_MS) {
            return@withContext lastKnown.toLatLon()
        }

        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null) {
            if (lastKnown != null) {
                Log.w(TAG, "定位开关未开启，退回 lastKnownLocation")
                return@withContext lastKnown.toLatLon()
            }
            throw IOException("定位服务未开启（请在系统设置中打开位置信息）")
        }

        // 后台可能因权限受限而抛 SecurityException，这里统一吞掉并退回 lastKnown
        val fresh = runCatching {
            withTimeoutOrNull(TIMEOUT_MS) { awaitSingleLocation(lm, provider) }
        }.onFailure { Log.w(TAG, "请求实时定位失败：${it.message}") }.getOrNull()

        val loc = fresh ?: lastKnown ?: throw IOException("定位超时且无历史位置，请到开阔处重试")
        loc.toLatLon()
    }

    private fun Location.toLatLon() = LatLon(latitude, longitude)

    @SuppressLint("MissingPermission")
    private suspend fun awaitSingleLocation(lm: LocationManager, provider: String): Location? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                lm.getCurrentLocation(provider, signal, executor) { location ->
                    if (cont.isActive) cont.resume(location)
                }
            }
        } else {
            suspendCancellableCoroutine { cont ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (cont.isActive) cont.resume(location)
                    }

                    @Deprecated("Deprecated in API 29")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                }
                lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                cont.invokeOnCancellation { lm.removeUpdates(listener) }
            }
        }
}
