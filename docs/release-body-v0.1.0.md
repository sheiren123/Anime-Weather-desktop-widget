同一套角色素材与「天气 → 表情」映射，Windows 桌面挂件 0.1.0 + Android 小组件 0.1.1。

## 下载

| 平台 | 文件 | 说明 |
|---|---|---|
| Windows | `AnimeWeatherWidget-Desktop-0.1.0-portable.exe` | 便携版，免安装，83.8MB。未签名，首次运行若提示"Windows 已保护你的电脑"，点「更多信息 → 仍要运行」 |
| Android | `AnimeWeatherWidget-0.1.1-debug.apk` | 桌面小组件（2×2 / 4×2），debug 签名，17.3MB |

校验值见附件 `sha256.txt`，各端使用说明见 `PC-usage.txt`（PC）与 `Android-usage.txt`（Android）。

## 表情映射

| 天气 | 表情 |
|---|---|
| 晴 | 开心 |
| 雨 | 委屈 |
| 多云 | 平静 |
| 雪 | 惊讶 |
| 晴夜 | 困倦 |
| 雷阵雨 | 害怕 |

## 主要特性

- **天气源**：小米天气 wtr-v3（非官方接口）优先，失败自动降级 Open-Meteo，界面与日志标注来源
- **定位**：PC 端 IP 粗定位（中文地名）可手动搜索城市；Android 端系统定位，拒绝授权时显示占位不崩溃
- **刷新**：PC 每 30 分钟自动刷新 + 手动刷新；Android 用 WorkManager 每 30 分钟（HyperOS 需把应用省电设为「无限制」）；失败保留上一次成功画面
- **形态**：PC 卡片 2×2 / 卡片 4×2 / 透明桌宠（呼吸动画）；Android 小组件 2×2 / 4×2
- **交互**：点击人物播放「惊讶 → 开心 → 恢复」短反应，点击 ↻ 立即刷新

## 注意

- 个人非商业项目。角色素材为 AI 生成（保留"豆包AI生成"水印），造型接近初音未来，仅供学习交流，请勿商用。
- 小米天气接口为非官方接口，可能随时失效，失效时自动降级，不影响使用。
- 天气数据由 [Open-Meteo.com](https://open-meteo.com/) 提供（CC BY 4.0）。

### 校验值

```
968aa19b22824144159aed5a9d4d6193d8867cfa07017c48c42a58f4cc31e76b  AnimeWeatherWidget-Desktop-0.1.0-portable.exe
7e40adc45e172b7760bd02664ea0912cc4ed1f5608ae3ebb40c05d85651c078d  AnimeWeatherWidget-0.1.1-debug.apk
```
