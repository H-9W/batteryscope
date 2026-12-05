<div align="center">
  <img src="docs/assets/banner.jpg" alt="电量检测系统 BatteryScope" width="100%" />
</div>

<div align="center">

<h3>电量检测系统 · BatteryScope</h3>

<p>纯 Java 编写的 Android 电量 / 功耗监测工具。全中文界面，融 ColorOS 15 的柔和底色与 ColorOS 16 的液态玻璃，Root 与 Shizuku 双通道激活。</p>

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![targetSdk](https://img.shields.io/badge/targetSdk-36-4285F4?style=flat-square)
![Java](https://img.shields.io/badge/Java-4.9k%20lines-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![Size](https://img.shields.io/badge/APK-374%20KB-7C3AED?style=flat-square)
![Deps](https://img.shields.io/badge/deps-none-6B7280?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**下载 APK**](../../releases/latest) &nbsp;·&nbsp; [使用说明](docs/使用说明.md) &nbsp;·&nbsp; [English](README_EN.md) &nbsp;·&nbsp; [问题反馈](../../issues)

</div>

---

## 界面预览

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/01-%E6%A6%82%E8%A7%88-%E6%B5%85%E8%89%B2.png" width="260" /><br /><sub><b>概览 · 浅色</b><br />环形表盘 + 实时功率 / 电压 / 温度</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/02-%E6%A6%82%E8%A7%88-%E6%B7%B1%E8%89%B2.png" width="260" /><br /><sub><b>概览 · 深色</b><br />就地换肤，滚动位置不丢</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/03-%E8%80%97%E7%94%B5%E6%8E%92%E8%A1%8C.png" width="260" /><br /><sub><b>耗电排行</b><br />1 / 7 / 15 / 30 天，最高与最少双视角</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/04-%E7%94%B5%E6%B1%A0%E8%AF%A6%E6%83%85.png" width="260" /><br /><sub><b>电池详情</b><br />功率 / 电流 / 电压趋势与健康度</sub></td>
    <td align="center"><img src="docs/screenshots/05-%E8%AE%BE%E7%BD%AE.png" width="260" /><br /><sub><b>设置</b><br />激活、采样、玻璃模糊、主题、悬浮胶囊</sub></td>
    <td align="center"><img src="docs/screenshots/06-%E7%89%88%E6%9C%AC%E5%8E%86%E5%8F%B2.png" width="260" /><br /><sub><b>版本历史</b><br />更新说明与口径速查</sub></td>
  </tr>
</table>

> 截图为真机实拍（OPPO PELM00，ColorOS 16）。拍摄时设备处于满电充电态，故损耗与排行数据为 0；数据自安装 / 激活后开始累积。

## 它能做什么

| 模块 | 内容 |
| --- | --- |
| **概览** | 环形电量表盘、充放电状态、功率（W）、电压（V）、温度（℃）、数据来源标识 |
| **今日损耗** | 今日损耗（mAh）、折算电量百分比、损耗速率（%/h）、24 小时分时柱图、屏幕 / 处理器 / 待机分项 |
| **耗电排行** | 1 / 7 / 15 / 30 天窗口，损耗最高与损耗最少两个视角，冠军卡 + 完整列表 + 占比条 |
| **电池详情** | 功率 / 电流 / 电压实时趋势曲线、峰值与均值、满充容量 / 设计容量 / 健康度 / 循环次数 |
| **设置** | Root / Shizuku 激活与状态、采样间隔（1 秒 / 5 秒 / 10 秒 / 1 分钟）、玻璃模糊强度、深浅主题、桌面悬浮胶囊、使用情况访问权限、CSV 导出、统计口径 |

## 设计细节

- **液态玻璃卡片**：卡片实时采样背景的 1/8 分辨率高斯模糊副本作为 `BitmapShader`，`CLAMP` 采样保证列表滚动时玻璃不错位、不出现灰块。
- **悬浮玻璃导航栏**：底部圆角胶囊 + 选中态高亮；分段选择器（采样间隔、1/7/15/30 天、损耗最高 / 最少）与导航栏均支持**按住滑动**切换，高亮块跟手、松手吸附最近一项，轻点同样生效。
- **就地换肤**：深浅主题切换不重启 Activity，用旧界面快照淡出做交叉淡化，滚动位置保持不变。
- **绝对时间对齐采样**：1 秒 / 5 秒 / 10 秒 / 1 分钟按整秒边界对齐，实测抖动 ≤ 2 ms。
- **桌面悬浮胶囊**：显示电量 / 功率 / 温度，可拖动，点击进入应用，应用在前台时自动隐藏避免遮挡。
- **零依赖体积**：不使用 AndroidX / Material，全部框架原生 View 自绘，APK 仅 374 KB。

## 工作原理

```mermaid
flowchart LR
  A["ACTION_BATTERY_CHANGED<br/>BatteryManager"] --> R["BatteryReader"]
  S["Root（su + sysfs）<br/>Shizuku（系统服务 dump）"] --> R
  R --> DB[("SQLite<br/>采样 / 每日损耗")]
  BS["dumpsys batterystats -c"] --> P["BsParser"]
  P --> DB
  DB --> E["StatsEngine<br/>损耗 · 功率 · 健康度"]
  E --> U["概览 · 排行 · 详情 · 设置"]
  R --> O["悬浮胶囊 OverlayCapsule"]
```

1. **实时读数**：`ACTION_BATTERY_CHANGED` + `BatteryManager`，免激活即可用。
2. **激活后增强**：Root 读 `sysfs`（`/sys/class/power_supply/battery|bms|primary|Battery|maxfg`），Shizuku 走系统服务 `dump`。sysfs 值缓存 15 分钟供高频刷新复用，避免频繁拉起 `su`。
3. **总量损耗**：优先 `charge_counter` 差值（µAh → mAh），无该节点时按电流积分。
4. **功率**：`P = U × I`（mW），电流按 `current_now` 的 µA / mA 自动判定。
5. **应用归因**：每 10 分钟解析 `dumpsys batterystats -c`，按 UID 差分估算耗电，按天累计进 `drain_daily`，窗口内求和得到排名。
6. **电池健康**：`charge_full / charge_full_design`（需激活）。

## 快速开始

**环境要求**：Android 8.0+（API 26），适配 MIUI / HyperOS、ColorOS / realme UI、OriginOS、HarmonyOS（安卓兼容）、原生 AOSP。

**1. 安装**

从 [Releases](../../releases/latest) 下载 `BatteryScope-1.0.0.apk`（应用显示名为「电量检测系统」），用文件管理器直接安装（ColorOS / OriginOS 需允许「安装未知应用」）。

ADB 安装注意：ColorOS 会拦截普通 `adb install`（`OPLUS_ADB_INSTALL_CANCEL`），可用 Root 通道：

```bash
adb push BatteryScope-1.0.0.apk /data/local/tmp/bs.apk
adb shell "su -c 'pm install -r -d --user 0 /data/local/tmp/bs.apk'"
```

**2. 激活（可选但推荐）**

- **Root**：Magisk / KernelSU 弹窗中允许 `su`，即可读取全部 sysfs 与 `batterystats`。
- **Shizuku**：安装 Shizuku 并启动服务后，在应用内点「授权」，走系统服务只读命令。
- **未激活**：仍可查看实时电量、功率、电压、温度与总损耗，只是没有 sysfs 明细与应用级归因。

**3. 权限**

- 「使用情况访问权限」：把耗电归到正在前台使用的 App。
- 后台保活：ColorOS 请在「电池 → 应用耗电管理」允许自启动与后台运行。

详细的激活步骤、机型差异与常见问题见 [docs/使用说明.md](docs/使用说明.md)。

## 从源码构建

不依赖 Gradle / AGP，直接用 Android SDK 命令行工具链（aapt2 → javac → d8 → zipalign → apksigner）：

```powershell
# 需要：JDK 17、Android SDK（platform android-36、build-tools 36.0.0）
powershell -ExecutionPolicy Bypass -File .\build.ps1
# 产物：dist\电量检测系统-1.0.0.apk
```

自行准备签名密钥（仓库不包含任何签名材料）：

```bash
keytool -genkeypair -keystore tools/batteryscope.keystore -alias batteryscope \
  -keyalg RSA -keysize 2048 -validity 36500 \
  -storepass batteryscope -keypass batteryscope -dname "CN=BatteryScope"
```

说明：

- `aapt2` 无法解析含中文的目录名，`build.ps1` 会把 `app\` 与 `libs\` 复制到 `%TEMP%\bsbuild`（纯 ASCII 路径）构建，产物回拷到 `dist\`。
- Shizuku 依赖 `dev.rikka.shizuku:api:13.1.5` 与 `provider:13.1.5`，已解出为 `libs\api-classes.jar`、`libs\provider-classes.jar`。

## 目录结构

```
电量检测系统/
├─ build.ps1                     手工构建脚本（aapt2 → javac → d8 → zipalign → apksigner）
├─ dist/                         本地构建输出（已 gitignore，正式包走 Releases）
├─ libs/                         Shizuku api/provider classes.jar
├─ tools/                        本机签名材料（已 gitignore）
├─ app/
│  ├─ AndroidManifest.xml        权限、前台服务、Shizuku Provider、开机自启
│  ├─ res/                       图标（各密度 + 自适应）、字符串、颜色、样式
│  └─ src/com/batteryscope/app/
│     ├─ App C Prefs Ui Fmt Version
│     ├─ core/  Shell（Root/Shizuku 双通道）ShizukuBridge
│     ├─ data/  Snap BatteryReader BsParser Db Repo StatsEngine CsvExport
│     ├─ svc/   MonitorService（前台采样）BootReceiver OverlayCapsule（桌面胶囊）
│     └─ ui/    MainActivity Backdrop BackdropView Blur GlassCard RingGauge
│               LineChart BarChart NavBar Chips Shapes IconLoader Page
│               DashboardPage RankingPage DetailPage SettingsPage
└─ docs/                         使用说明、截图、仓库横幅
```

代码规模：35 个 Java 文件、约 4,900 行，`minSdk 26` / `targetSdk 36`，包名 `com.batteryscope.app`。

## 已知限制

- 应用级耗电归因依赖系统 `batterystats`，未激活时只能统计总量与实时功耗。
- 数据从安装 / 激活后开始累积，历史窗口需要时间填充。
- 部分机型（如 OPPO PELM00）框架回报的 `voltage` 为无效值，未激活时电压显示 `--`，激活后由 sysfs 提供准确值。
- 部分机型 sysfs 无 `cycle_count` 节点，详情页会显示「无该节点」。
- 免 Root 的 Shizuku 通道只能 dump 系统服务，无法读取 sysfs 明细。

## 路线图

- [ ] 排行支持按应用查看单日分时曲线
- [ ] 无 Root 场景下基于 `batterystats` 反推电压 / 电流估算
- [ ] 桌面小组件（Widget）形态的监控卡
- [ ] 损耗数据导出为可视化 HTML 报告
- [ ] 更多厂商机型适配测试（欢迎提 issue 附 `dumpsys battery` 输出）

## 常见问题

<details>
<summary><b>为什么今日损耗显示 0 mAh？</b></summary>

设备处于充电状态时系统不累计放电量，拔掉充电器后自动开始累积；未激活时只有总量统计，激活后才有更细的分项。
</details>

<details>
<summary><b>电压显示「--」是怎么回事？</b></summary>

部分厂商（如 OPPO）在框架层回报的 `voltage` 为无效值。激活 Root / Shizuku 后读取 sysfs 的 `voltage_now` 即可显示准确读数。
</details>

<details>
<summary><b>必须 Root 吗？</b></summary>

不必。免激活即可看实时电量、功率、温度与总损耗；Shizuku 提供无需 Root 的只读增强；Root 是完整能力（sysfs 明细、健康度、循环次数）的前置条件。
</details>

<details>
<summary><b>ColorOS 安装被拦截怎么办？</summary>

系统会返回 `OPLUS_ADB_INSTALL_CANCEL`。可在手机上用文件管理器手动安装，或用上文 Root 通道的 `pm install` 命令。
</details>

## 隐私

应用**不申请网络权限**，不联网、不上传任何数据；全部读数与历史记录只写入本机 SQLite，可随时在设置中导出或清除。详见 [PRIVACY.md](PRIVACY.md)。

## 许可

代码以 [MIT License](LICENSE) 开源。第三方依赖 Shizuku（`dev.rikka.shizuku`）遵循其原始许可，仅以编译产物形式随构建使用。

<div align="center"><sub>如果这个项目对你有帮助，欢迎点一个 ⭐ Star</sub></div>
