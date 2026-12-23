package com.animeweather.widget.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.animeweather.widget.data.WeatherCode
import com.animeweather.widget.data.WeatherDataSource
import com.animeweather.widget.data.WeatherRepository
import com.animeweather.widget.data.WeatherState
import com.animeweather.widget.mapping.ExpressionMapper
import com.animeweather.widget.widget.updateAllWeatherWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 配置页状态：
 * - 假数据调试模式（开关打开）：切换天气代码 → 假数据源 → 更新缓存 → 刷新小组件（第一轮链路）；
 * - 真实模式（开关关闭）：走 WeatherRepository 真实链路（定位权限 → 小米 wtr-v3 → Open-Meteo 降级）；
 * - “立即刷新小组件”按钮：按当前模式执行一次 fetch。
 */
class ConfigViewModel(app: Application) : AndroidViewModel(app) {

    data class UiState(
        val state: WeatherState? = null,
        val selectedFakeCode: WeatherCode = WeatherCode.DEFAULT_FAKE,
        val fakeMode: Boolean = false,
        val busy: Boolean = false,
        val tip: String = ""
    )

    private val _ui = MutableLiveData(UiState())
    val ui: LiveData<UiState> = _ui

    init {
        reload()
    }

    private fun reload() {
        val app = getApplication<Application>()
        val cached = WeatherRepository.cached(app)
        val fake = cached?.takeIf { it.source == WeatherDataSource.FAKE }?.code
            ?: WeatherRepository.fakeCode(app)
        _ui.value = UiState(
            state = cached,
            selectedFakeCode = fake,
            fakeMode = WeatherRepository.isDebugFake(app)
        )
    }

    /** 点击某个假数据天气按钮：写入假数据代码并开启调试假数据模式，然后立刻刷新。 */
    fun selectFakeWeather(code: WeatherCode) {
        val app = getApplication<Application>()
        WeatherRepository.setFakeCode(app, code)
        launchFetch(selectedFakeCode = code, fakeMode = true)
    }

    /** 切换“调试假数据模式”。关闭后立刻尝试一次真实天气（无定位权限时会显示占位状态）。 */
    fun setFakeMode(enabled: Boolean) {
        val app = getApplication<Application>()
        if (WeatherRepository.isDebugFake(app) == enabled) return
        WeatherRepository.setDebugFake(app, enabled)
        if (enabled) {
            launchFetch(selectedFakeCode = _ui.value?.selectedFakeCode ?: WeatherRepository.fakeCode(app), fakeMode = true)
        } else {
            launchFetch(selectedFakeCode = _ui.value?.selectedFakeCode ?: WeatherCode.DEFAULT_FAKE, fakeMode = false)
        }
    }

    /** 配置页手动刷新入口：按当前模式刷新一次。 */
    fun refreshNow() {
        val app = getApplication<Application>()
        val cur = _ui.value
        launchFetch(
            selectedFakeCode = cur?.selectedFakeCode ?: WeatherRepository.fakeCode(app),
            fakeMode = WeatherRepository.isDebugFake(app)
        )
    }

    private fun launchFetch(selectedFakeCode: WeatherCode, fakeMode: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _ui.value = _ui.value?.copy(busy = true, fakeMode = fakeMode, selectedFakeCode = selectedFakeCode, tip = "正在刷新…")
            try {
                val state = withContext(Dispatchers.IO) { WeatherRepository.fetch(app) }
                updateAllWeatherWidgets(app)
                val tip = when {
                    state.message != null -> "占位状态：${state.message}（已写入小组件占位图）"
                    state.source == WeatherDataSource.FAKE ->
                        "已切换：${state.code.label} → 角色表情「${ExpressionMapper.labelOf(state.code)}」"
                    else ->
                        "已刷新：${state.code.label} → 表情「${ExpressionMapper.labelOf(state.code)}」，来源=${state.source.displayName}"
                }
                _ui.value = UiState(
                    state = state,
                    selectedFakeCode = state.code.takeIf { state.source == WeatherDataSource.FAKE } ?: selectedFakeCode,
                    fakeMode = WeatherRepository.isDebugFake(app),
                    busy = false,
                    tip = tip
                )
            } catch (t: Throwable) {
                _ui.value = _ui.value?.copy(
                    busy = false,
                    tip = "刷新失败（已保留上一次成功画面）：${t.message}"
                )
            }
        }
    }
}
