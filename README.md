# 天气表情挂件

同一套角色素材与「天气 → 表情」映射，两个端：

| 目录 | 平台 | 说明 |
|---|---|---|
| 根目录（本 README） | Windows | Electron 桌面挂件，三种形态：卡片 2×2 / 卡片 4×2 / 透明桌宠 |
| [`android/`](android/README.md) | Android | Glance 桌面小组件，2×2 / 4×2，WorkManager 30 分钟刷新 |

## PC 端（Windows）

形态为透明无边框置顶窗口，支持 **卡片 2×2 / 卡片 4×2 / 透明桌宠** 三种形态。

![卡片 2×2](docs/preview-card-2x2.png)
![卡片 4×2](docs/preview-card-4x2.png)
![桌宠](docs/preview-pet.png)

## 功能

- **天气驱动表情**：与 Android 端完全一致的映射表
  | 天气代码 | 天气 | 表情 |
  |---|---|---|
  | SUNNY | 晴 | 开心 |
  | RAINY | 雨 | 委屈 |
  | CLOUDY | 多云 | 平静 |
  | SNOW | 雪 | 惊讶 |
  | NIGHT | 晴夜 | 困倦 |
  | THUNDER | 雷阵雨 | 害怕 |
  | UNKNOWN / 无数据 | 占位 | 占位图 |
- **数据源**：有坐标时先请求小米天气 wtr-v3（非官方公开接口，集中在 `src/weather.js`），失败/字段异常/未识别代码时自动降级 Open-Meteo，并在日志与设置页标注来源（“小米天气接口” / “Open-Meteo 降级”）。
- **定位**：PC 无系统定位权限，默认 IP 粗定位（`ipwho.is?lang=zh-CN`，失败用 `ip-api.com`），城市名中文；设置页可搜索城市（Open-Meteo Geocoding）手动锁定。
- **刷新**：每 30 分钟自动刷新；点击挂件上的 ↻ 或右键菜单“立即刷新”。刷新失败不覆盖缓存，保留上一次成功画面，日志记录原因。
- **形态**：
  - **卡片 2×2**（232×232）：人物铺满，底部半透明胶囊只显示「天气 温度」和 ↻；
  - **卡片 4×2**（464×232）：左侧人物，右侧半透明面板显示天气与温度；
  - **桌宠**（200×200）：只显示人物，带呼吸动画。
- **交互**：按住任意位置拖动；单击人物触发「惊讶 → 开心 → 恢复」短反应与弹跳；右键弹出菜单；托盘图标左键显示/隐藏、双击打开设置。
- **设置页**：当前状态、形态、始终置顶 / 鼠标穿透 / 开机自启、城市搜索与 IP 定位切换、调试天气（6 种假数据）、日志目录入口。

## 运行与打包

```bash
npm install                # 如访问 GitHub 慢：ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/
npm start                  # 开发运行
npm run dist               # 打包 dist/AnimeWeatherWidget-Desktop-<version>-portable.exe
```

打包环境变量（国内网络）：

```bash
ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/
ELECTRON_BUILDER_BINARIES_MIRROR=https://npmmirror.com/mirrors/electron-builder-binaries/
CSC_IDENTITY_AUTO_DISCOVERY=false
```

便携 exe 未做代码签名，首次运行 SmartScreen 可能提示“已保护你的电脑”，点「更多信息 → 仍要运行」。

## 文件结构

```
AnimeWeatherWidgetDesktop/
├─ package.json            electron-builder 配置（portable, x64）
├─ src/
│  ├─ main.js              主进程：窗口/托盘/菜单/IPC/刷新调度/尺寸守卫
│  ├─ preload.js           contextBridge 暴露的 API
│  ├─ weather.js           小米 wtr-v3 → Open-Meteo 降级、IP 定位、城市搜索、映射规则
│  └─ store.js             state.json 读写（设置 + 上次成功天气）
├─ renderer/
│  ├─ index.html / style.css / app.js   挂件界面（三种形态共用）
│  ├─ settings.html / settings.js       设置窗口
│  └─ assets/ic_expr_*.png              6 张 1024×1024 透明表情图（同 Android 端）
└─ build/                  icon.ico / icon.png / tray.png
```

## 运行数据位置

- 设置与缓存：`%APPDATA%\anime-weather-widget-desktop\state.json`
- 日志：`%APPDATA%\anime-weather-widget-desktop\logs\weather.log`（记录每次数据来源、降级原因、保留旧画面的说明）

## 已排查的 Windows 实现细节

- 本机为 125% 缩放：无边框透明窗口在连续 `setPosition` 移动时会被系统偶发改尺寸（实测拖动中窗口高度/宽度 +1px 递增）。已改为拖动时每次 `setBounds` 锁定设计尺寸，并在 `resize` 事件上加了尺寸守卫，拖动与点击测试后尺寸保持 232×232。
- `state.json` 读取兼容 UTF-8 BOM（手工改配置不会导致回退默认值）。
- 主进程 `uncaughtException` / `unhandledRejection` 只写日志不弹框、不退出。

## 数据来源与声明

- 天气数据由 [Open-Meteo.com](https://open-meteo.com/) 提供（CC BY 4.0，非商业使用）。
- 小米天气 wtr-v3 为非官方接口，仅作个人学习自用，可能随时失效。
- 角色素材为 AI 生成（保留"豆包AI生成"水印），造型接近初音未来，仅供个人非商业使用；对外分发/开源前请自行评估素材版权。
- 本项目为个人非商业项目，代码以 [MIT License](LICENSE) 开源。
