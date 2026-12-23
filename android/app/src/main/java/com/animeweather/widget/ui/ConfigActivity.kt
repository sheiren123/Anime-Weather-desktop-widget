package com.animeweather.widget.ui

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.animeweather.widget.R
import com.animeweather.widget.data.WeatherCode
import com.animeweather.widget.data.source.LocationProvider
import com.animeweather.widget.mapping.ExpressionMapper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 配置页 / 手动刷新页：
 * - 预览当前缓存状态对应的角色表情、天气、来源（小米天气接口 / Open-Meteo 降级 / 假数据 / 占位）；
 * - “调试模式：使用假数据”开关：开=假数据映射验证，关=真实天气链路；
 * - 6 个假数据天气按钮：切换代码并立即刷新小组件（同时会打开调试开关）；
 * - “立即刷新小组件”：按当前模式刷新一次；
 * - 真实模式首次进入时动态申请定位权限（拒绝则小组件显示“请授予位置权限”占位图，不崩溃）。
 */
class ConfigActivity : AppCompatActivity() {

    private val viewModel: ConfigViewModel by viewModels()

    private lateinit var imgPreview: ImageView
    private lateinit var tvExpression: TextView
    private lateinit var tvWeather: TextView
    private lateinit var tvSource: TextView
    private lateinit var tvUpdated: TextView
    private lateinit var tvTip: TextView
    private lateinit var btnRefresh: Button
    private lateinit var gridWeather: GridLayout
    private lateinit var switchFake: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)

        imgPreview = findViewById(R.id.imgPreview)
        tvExpression = findViewById(R.id.tvExpression)
        tvWeather = findViewById(R.id.tvWeather)
        tvSource = findViewById(R.id.tvSource)
        tvUpdated = findViewById(R.id.tvUpdated)
        tvTip = findViewById(R.id.tvTip)
        btnRefresh = findViewById(R.id.btnRefresh)
        gridWeather = findViewById(R.id.gridWeather)
        switchFake = findViewById(R.id.switchFake)

        btnRefresh.setOnClickListener { viewModel.refreshNow() }
        switchFake.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked != viewModel.ui.value?.fakeMode) {
                viewModel.setFakeMode(isChecked)
            }
            if (!isChecked) requestLocationPermissionIfNeeded()
        }
        buildCodeButtons()

        viewModel.ui.observe(this) { render(it) }
        requestLocationPermissionIfNeeded()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            // 授权或拒绝都刷新一次：拒绝时仓库写入“请授予位置权限”占位状态，小组件显示占位图
            viewModel.refreshNow()
        }
    }

    private fun requestLocationPermissionIfNeeded() {
        if (viewModel.ui.value?.fakeMode == true) return
        if (!LocationProvider.hasPermission(this)) {
            requestPermissions(LocationProvider.missingPermissions(), REQ_LOCATION)
        }
    }

    private fun buildCodeButtons() {
        gridWeather.removeAllViews()
        val codes = WeatherCode.entries.filter { it != WeatherCode.UNKNOWN }
        codes.forEach { code ->
            val btn = Button(this).apply {
                isAllCaps = false
                tag = code
                setOnClickListener { viewModel.selectFakeWeather(code) }
            }
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(6, 6, 6, 6)
            }
            gridWeather.addView(btn, lp)
        }
    }

    private fun render(ui: ConfigViewModel.UiState) {
        val state = ui.state
        val code = state?.code ?: WeatherCode.UNKNOWN

        imgPreview.setImageResource(ExpressionMapper.drawableOf(code))

        tvExpression.text = when {
            state == null -> "尚未刷新：点击下方按钮刷新一次"
            state.message != null -> state.message
            else -> "角色表情：${ExpressionMapper.labelOf(code)}"
        }
        tvWeather.text = if (state == null || state.message != null) {
            "天气：—"
        } else {
            val temp = state.temperatureC?.let { "  $it°C" } ?: ""
            "天气：${state.code.label}$temp"
        }
        tvSource.text = "数据来源：${state?.source?.displayName ?: "未获取"}"
        tvUpdated.text = "更新时间：${
            state?.updatedAtMillis?.takeIf { it > 0 }?.let { formatTime(it) } ?: "—"
        }"
        tvTip.text = ui.tip
        btnRefresh.isEnabled = !ui.busy

        if (switchFake.isChecked != ui.fakeMode) {
            switchFake.setOnCheckedChangeListener(null)
            switchFake.isChecked = ui.fakeMode
            switchFake.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked != viewModel.ui.value?.fakeMode) {
                    viewModel.setFakeMode(isChecked)
                }
                if (!isChecked) requestLocationPermissionIfNeeded()
            }
        }

        for (i in 0 until gridWeather.childCount) {
            val btn = gridWeather.getChildAt(i) as Button
            val c = btn.tag as WeatherCode
            val marker = if (c == ui.selectedFakeCode) "▶ " else ""
            btn.text = "$marker${ExpressionMapper.labelOf(c)} · ${c.label}"
        }
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(millis))

    companion object {
        private const val REQ_LOCATION = 4101
    }
}
