# 天气表情小组件（AnimeWeatherWidget）

Android 原生桌面小组件：根据当前天气显示同一动漫角色的不同表情图。
目标设备：小米 17 Pro Max / HyperOS 4.0.8.0。

**当前状态：0.1.1（versionCode 2）已编译通过，APK 在 `dist/AnimeWeatherWidget-0.1.1-debug.apk`。** 0.1.0 在真机可正常显示小组件；0.1.1 按用户反馈改版：去掉白色卡片底，改为透明贴纸风（人物铺满 2×2 格子，1024 原图、清理发丝封闭区残留棋盘格、水印保留）；文字只保留「天气 + 温度」，底部深色半透明胶囊承载；点击人物有一次性短互动（惊讶 → 开心 → 恢复，约 1 秒），点击文字打开配置页，点击 ↻ 刷新。真机效果待验证。

- 第一轮：项目结构、2×2 / 4×2 Glance 小组件、天气→表情映射层、WeatherRepository 骨架、配置页、假数据链路。
- 第二轮：真实天气链路（定位权限 → 小米天气 wtr-v3 → Open-Meteo 降级）、权限被拒占位图。
- 第三轮：WorkManager 30 分钟周期刷新、HyperOS 省电策略提示、失败保留上一次成功图片并记录日志。

## 数据来源与降级逻辑

1. 配置页「调试模式：使用假数据」打开时：只用 `FakeWeatherSource`，来源标注“假数据（调试）”，不联网不定位（用于验证映射）。
2. 调试模式关闭（默认）时：
   - 无定位权限 → 写入占位状态 `请授予位置权限`（小组件显示占位图 + 文案，不崩溃），不发网络请求；
   - 有权限 → `LocationProvider` 取经纬度（lastKnownLocation 优先，60 分钟内有效；否则请求单次定位，8 秒超时）；
   - 先请求**小米天气接口** `weatherapi.market.xiaomi.com/wtr-v3/weather/all?latitude=..&longitude=..`；
     成功：来源显示“小米天气接口”；
   - 小米接口任何异常（网络 / 字段变化 / 未知天气代码）→ 自动降级**Open-Meteo** `api.open-meteo.com/v1/forecast`（无需 Key）；
     成功：来源显示“Open-Meteo 降级”，日志写明降级原因；
   - 两者都失败 → 抛异常，不写缓存，小组件保留上一次成功画面，Worker 返回 `Result.retry()`。

说明：小米天气接口是非官方接口，集中在 `XiaomiWeatherSource.kt`，字段解析做兼容并在注释中标注；它随时可能失效，失效时自动走 Open-Meteo，不影响使用。未写死城市名，未宣称“直接读取系统天气”。

日志过滤：`adb logcat -s WeatherRepo XiaomiWeather OpenMeteo LocationProvider RefreshWorker RefreshScheduler WeatherWidget`

## 映射表

| 天气代码 | 中文 | 角色表情 | 资源 |
|---|---|---|---|
| SUNNY | 晴 | 开心 | `ic_expr_happy.png` |
| RAINY | 雨 | 委屈 | `ic_expr_sad.png` |
| CLOUDY | 多云 | 平静 | `ic_expr_calm.png` |
| SNOW | 雪 | 惊讶 | `ic_expr_surprised.png` |
| NIGHT | 晴夜 | 困倦 | `ic_expr_sleepy.png` |
| THUNDER | 雷阵雨 | 害怕 | `ic_expr_scared.png` |
| UNKNOWN / 占位 | — | 占位图 | `ic_expr_placeholder.xml` |

小米代码与 Open-Meteo WMO 代码的归一化映射分别在 `XiaomiWeatherSource.mapXiaomiCode` 与 `OpenMeteoSource.mapWmoCode` 中，未识别代码会抛异常触发降级而不是误映射。

## 刷新机制与 HyperOS 适配

- 周期刷新：WorkManager `PeriodicWorkRequest`，间隔 30 分钟，唯一任务名 `weather_periodic_refresh`，需联网约束，指数退避重试，`App.onCreate` 中幂等注册（打开过一次 App 即生效）。
- 手动刷新：小组件上的「↻」→ `RefreshActionCallback` → 入队一次性任务；配置页「立即刷新小组件」直接刷新。
- 失败策略：`RefreshWorker` 捕获异常后不修改缓存，仅记录“保留上一次成功画面”日志并刷新小组件（仍显示旧图），返回 `Result.retry()`。
- 首次添加小组件且无缓存时，Provider 自动入队一次刷新。

**HyperOS 必须设置**：系统会节流后台任务，WorkManager 的 30 分钟只是期望值。请到
`系统设置 → 应用 → 应用管理 → 天气表情小组件 → 省电策略 → 无限制`（不同 HyperOS 版本可能写作“应用信息 → 省电策略”），并建议允许“自启动”。不设置时更新可能延迟数小时，可随时点小组件“↻”手动刷新。应用内配置页底部同样写有该提示。

定位权限说明：只申请前台定位（精确/大致位置）。Android 11+ 后台执行周期任务时若只有前台定位权限，系统可能拒绝实时定位，此时退回 `lastKnownLocation`；若想后台稳定定位，可在系统设置把位置权限改为“始终允许”。

## 构建与验收

1. 构建环境（本机已装在 `D:\AndroidToolchain`，未使用 Android Studio）：JDK 用 PyCharm 自带 JBR 21，Android SDK 为 cmdline-tools + platform-34 rev3 + build-tools 34.0.0 + platform-tools，Gradle 8.7，依赖缓存放在 `D:\AndroidToolchain\gradle-home`。构建命令（Git Bash）：
   ```bash
   export JAVA_HOME="D:\pycharm\PyCharm 2025.3.6.1\jbr"
   export ANDROID_HOME="D:\AndroidToolchain\sdk"
   export GRADLE_USER_HOME="D:\AndroidToolchain\gradle-home"
   cd D:/WorkBuddyFiles/AnimeWeatherWidget
   /d/AndroidToolchain/gradle-8.7/bin/gradle.bat --no-daemon assembleDebug
   ```
   产物在 `app/build/outputs/apk/debug/app-debug.apk`，已复制为 `dist/AnimeWeatherWidget-0.1.0-debug.apk`（debug 签名，仅自用；安装需允许“安装未知应用”）。
   注意：Google 的 `dl.google.com` 在本机 curl 很快、Java 下载器会卡住，所以 SDK 包一律用 curl 从官方/腾讯镜像 `https://mirrors.cloud.tencent.com/AndroidSDK/` 下载后手动解压。
   附：2026-12-23 实测小米 wtr-v3 的必需参数为 `locale=zh_CN&isGlobal=false&appKey=weather20151024&sign=zUFJoAR2ZVrVfjd3U1fdLHIh2ko&romVersion=OS2.0.1.0`，响应里 `current.weather` 为字符串（如 `"1"`）、`current.temperature` 为 `{unit,value}`。
2. 运行到真机/模拟器，打开 App：首次进入会弹出定位权限请求。
   - 拒绝：配置页与小组件显示占位图 + “请授予位置权限”，不崩溃。
   - 允许：点“立即刷新小组件”，来源应显示“小米天气接口”或“Open-Meteo 降级”（看 logcat 确认走了哪条）。
3. 打开“调试模式：使用假数据”，点 6 个天气按钮，确认桌面 2×2 / 4×2 小组件同步切换表情，来源显示“假数据（调试）”。
4. 长按桌面添加「天气表情 2×2」与「天气表情 4×2」；点“↻”手动刷新；观察 logcat。
5. 模拟降级：飞行模式/断网刷新应保留上一次图片并输出 `刷新失败，保留上一次成功画面`；小米接口异常可在 logcat 看到 `小米天气接口失败，自动降级 Open-Meteo`。

## 目录结构

```
app/src/main/java/com/animeweather/widget/
├─ App.kt                     启动时注册周期刷新 + HyperOS 提示日志
├─ data/                      WeatherCode / WeatherState / WeatherRepository（路由 + 缓存）
│  └─ source/                 WeatherSource / FakeWeatherSource / XiaomiWeatherSource / OpenMeteoSource
│                             LocationProvider / WeatherHttp
├─ mapping/                   ExpressionMapper（唯一映射表，固定不改）
├─ widget/                    WeatherWidgetProvider（2×2/4×2 两个 Provider + GlanceAppWidget + 刷新回调）
│                             WidgetRenderer（布局，固定不改）
├─ refresh/                   RefreshScheduler（手动 + 30 分钟周期）/ RefreshWorker（失败保留）
└─ ui/                        ConfigActivity / ConfigViewModel
app/src/main/res/
├─ drawable/                  ic_expr_*.png（6 张去底 512 表情图）+ ic_expr_placeholder.xml + ic_launcher.xml
├─ layout/activity_config.xml 配置页（含调试开关与省电提示）
├─ xml/                       weather_widget_info.xml（2×2）/ weather_widget_info_wide.xml（4×2）
└─ values/strings.xml
```

## 素材与合规说明（开源前必读）

- 6 张表情原图 1024×1024 RGB（棋盘格为烘焙的假透明），经脚本去除贴纸描边外棋盘格、保留描边与右下角「豆包AI生成」水印，缩至 512×512 RGBA。封闭的棋盘格口袋未去透，靠组件卡片底色 `#F3FAFB` 遮盖。
- 角色造型与某知名虚拟歌手高度相似，**仅限个人非商业使用**；水印未删除、未遮挡（符合生成合成内容标识要求）。
- 开源建议：代码采用 Apache-2.0，但 `res/drawable/ic_expr_*.png` 不纳入代码协议（或不入库、由使用者自备）；仓库名/应用名避免使用“小米/Xiaomi/HyperOS/初音未来”等商标；README 保留 Open-Meteo 署名；小米接口仅作可选数据源并注明非官方。正式公开前建议咨询律师。
- Open-Meteo：Weather data by Open-Meteo.com (CC BY 4.0)，免费额度限非商业用途。
