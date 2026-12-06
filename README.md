<div align="center">
  <img src="docs/assets/banner.jpg" alt="电量检测系统 BatteryScope" width="100%" />
</div>

<div align="center">

<h3>电量检测系统 · BatteryScope</h3>

<p>纯 Java 编写的 Android 电量 / 功耗监测工具。全中文界面，融 ColorOS 15 的柔和底色与 ColorOS 16 的液态玻璃，Root 与 Shizuku 双通道激活。</p>

![Version](https://img.shields.io/badge/version-1.0.3-2EA043?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![targetSdk](https://img.shields.io/badge/targetSdk-36-4285F4?style=flat-square)
![Java](https://img.shields.io/badge/Java-8.0k%20lines-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![Size](https://img.shields.io/badge/APK-414%20KB-7C3AED?style=flat-square)
![Deps](https://img.shields.io/badge/deps-none-6B7280?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**下载 APK**](../../releases/latest) &nbsp;·&nbsp; [使用说明](docs/使用说明.md) &nbsp;·&nbsp; [导出样例](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html) &nbsp;·&nbsp; [English](README_EN.md) &nbsp;·&nbsp; [问题反馈](../../issues)

</div>

---

## 界面预览

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/01-%E6%A6%82%E8%A7%88-%E6%B5%85%E8%89%B2.png" width="260" /><br /><sub><b>概览 · 浅色</b><br />环形表盘 + 实时功率 / 电压 / 温度</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/02-%E6%A6%82%E8%A7%88-%E6%B7%B1%E8%89%B2.png" width="260" /><br /><sub><b>概览 · 深色</b><br />零掉帧换肤，滚动位置不丢</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/03-%E8%80%97%E7%94%B5%E6%8E%92%E8%A1%8C.png" width="260" /><br /><sub><b>耗电排行</b><br />1 / 7 / 15 / 30 天，全部 / 应用 / 系统</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/04-%E7%94%B5%E6%B1%A0%E8%AF%A6%E6%83%85.png" width="260" /><br /><sub><b>电池详情</b><br />5Hz 实时波形与电池健康度</sub></td>
    <td align="center"><img src="docs/screenshots/05-%E8%AE%BE%E7%BD%AE.png" width="260" /><br /><sub><b>设置</b><br />激活、采样、玻璃模糊、主题、悬浮胶囊</sub></td>
    <td align="center"><img src="docs/screenshots/06-%E7%89%88%E6%9C%AC%E5%8E%86%E5%8F%B2.png" width="260" /><br /><sub><b>版本更新</b><br />当前版本更新内容与统计口径</sub></td>
  </tr>
</table>

> 截图为真机实拍（OPPO PELM00，ColorOS 16）。拍摄时设备处于满电充电态，故损耗与排行数据为 0；数据自安装 / 激活后开始累积。

## 它能做什么

| 模块 | 内容 |
| --- | --- |
| **概览** | 环形电量表盘、充放电状态、功率（W）、电压（V）、温度（℃）、预计可用时间、数据来源标识 |
| **今日损耗** | 今日损耗（mAh）、折算电量百分比、损耗速率（%/h）、24 小时分时柱图、屏幕 / 处理器 / 待机分项 |
| **耗电排行** | 1 / 7 / 15 / 30 天窗口，损耗最高与损耗最少两个视角，全部 / 应用 / 系统筛选，冠军卡 + 完整列表 + 占比条 |
| **电池详情** | 功率 / 电流 / 电压**实时波形**（5Hz 连续滚动，横轴贴住当前时刻）、峰值与均值、满充容量 / 设计容量 / 健康度 / 循环次数 |
| **多核验证** | A 框架电流、B sysfs 节点、C 电荷积分三路功率交叉校验，每路标注直读 / 积分 / 静止，显示两两偏差、一致性与综合值；默认开启 |
| **导出报告** | 一键导出单个自包含 HTML（概览指标、30 天柱图、组件占比、可搜索应用排行、采样明细），存到「下载/电量检测导出/」，离线可读 |
| **设置** | 数据通道、采样间隔（1 秒 / 5 秒 / 10 秒 / 1 分钟）、玻璃模糊强度、深浅主题、桌面悬浮胶囊、使用情况访问权限、HTML 导出、统计口径、多核验证开关 |

## 设计细节

- **液态玻璃卡片**：卡片实时采样背景的 1/8 分辨率高斯模糊副本作为 `BitmapShader`，`CLAMP` 采样保证列表滚动时玻璃不错位、不出现灰块。
- **悬浮玻璃导航栏**：底部圆角胶囊 + 选中态高亮；分段选择器（采样间隔、1/7/15/30 天、损耗最高 / 最少）与导航栏均支持**按住滑动**切换，高亮块跟手、松手吸附最近一项，轻点同样生效。
- **零掉帧换肤**：深浅主题切换拆成「快照 → 换色 → 重建」三帧流水线，重建帧被静态蒙版完全盖住，再 300 ms 交叉淡出；滚动位置保持不变。
- **绝对时间对齐采样**：1 秒 / 5 秒 / 10 秒 / 1 分钟按整秒边界对齐，实测抖动 ≤ 2 ms。
- **实时数据流**：一条常驻进程（Root `su -c` 循环 / Shizuku 远程进程）以 5Hz 直读 `current_now / voltage_now`，环形缓冲保存最近 3 分钟，波形、功率、ETA 与验证面板共用同一份数据。
- **多核验证**：A 取 `BatteryManager.CURRENT_NOW` × 框架电压（30 秒均值，电流失真时退化为框架电荷计数器积分），B 取 `sysfs current_now` × `voltage_now`（30 秒均值），C 取 `charge_counter` 的长窗线性回归；三路取可信源中位数，输出两两偏差与一致性。每路行内标注 `直读 / 积分 / 静止`，满电静置时 C 路输出 0 mW 而非「数据不足」。
- **电量口径**：电量与状态以系统状态栏广播的 `level / scale` 为准；ColorOS 的 `BATTERY_PROPERTY_CAPACITY` 可能长期回报 100，仅作缺失时兜底。
- **桌面悬浮胶囊**：显示电量 / 功率 / 温度，可拖动，点击进入应用，应用在前台时自动隐藏避免遮挡。
- **零依赖体积**：不使用 AndroidX / Material，全部框架原生 View 自绘，APK 仅 414 KB。

## 工作原理

```mermaid
flowchart LR
  A["ACTION_BATTERY_CHANGED<br/>BatteryManager"] --> R["BatteryReader"]
  S["Root（su）<br/>Shizuku（newProcess）"] --> LS["LiveStream<br/>5Hz 常驻采样"]
  S --> R
  LS --> R
  R --> DB[("SQLite<br/>采样 / day_stat / hour_stat")]
  BS["dumpsys batterystats -c"] --> P["BsParser"]
  P --> DB
  DB --> E["StatsEngine<br/>损耗 · 功率 · 健康度"]
  DB --> PV["PowerVerify<br/>A/B/C 三路校验"]
  DB --> H["HtmlExport<br/>单文件报告"]
  E --> U["概览 · 排行 · 详情 · 设置"]
  PV --> U
  LS --> O["悬浮胶囊 OverlayCapsule"]
```

1. **实时读数**：`ACTION_BATTERY_CHANGED` + `BatteryManager`，免激活即可用。
2. **激活后增强**：Root 读 `sysfs`（`/sys/class/power_supply/battery|bms|primary|Battery|maxfg`）；Shizuku 走 `IShizukuService.newProcess` 起的远程进程（`grep` 在系统侧完成，只回传需要的几十行）。实时数据由常驻进程流式送出，其余读数复用 75 秒缓存。
3. **总量损耗**：优先 `charge_counter` 差值（µAh → mAh），无该节点时按电流积分。
4. **功率**：`P = U × I`（mW），电流按 `current_now` 的 µA / mA 自动判定；展示取最近 3 秒均值。
5. **应用归因**：按采样间隔解析 `dumpsys batterystats -c`（1 秒间隔约每 5 秒一次，dump 本身有 200~400 ms 系统开销），按 UID 差分估算耗电，按天累计进 `drain_daily`；日 / 小时汇总走 `day_stat` / `hour_stat` 增量表。
6. **电池健康**：`charge_full / charge_full_design`（需激活），读不到时用「库仑计数 ÷ 当前百分比」反推。

## 快速开始

**环境要求**：Android 8.0+（API 26），适配 MIUI / HyperOS、ColorOS / realme UI、OriginOS、HarmonyOS（安卓兼容）、原生 AOSP。

**1. 安装**

从 [Releases](../../releases/latest) 下载 `BatteryScope-1.0.3.apk`（应用显示名为「电量检测系统」），用文件管理器直接安装（ColorOS / OriginOS 需允许「安装未知应用」）。

ADB 安装注意：ColorOS 会拦截普通 `adb install`（`OPLUS_ADB_INSTALL_CANCEL`），可用 Root 通道：

```bash
adb push BatteryScope-1.0.3.apk /data/local/tmp/bs.apk
adb shell "su -c 'pm install -r -d --user 0 /data/local/tmp/bs.apk'"
```

**2. 激活（可选但推荐）**

- **Root**：Magisk / KernelSU / APatch 弹窗中允许 `su`，即可读取全部 sysfs 与 `batterystats`。若系统里有 Root 但本应用未被允许，点「检测并激活」会自动跳到对应管理器的超级用户页。
- **Shizuku**：安装 Shizuku 并启动服务后，在应用内点「授权」，走远程进程只读命令。
- **未激活**：仍可查看实时电量、功率、电压、温度与总损耗，只是没有 sysfs 明细与应用级归因。

**3. 权限**

- 「使用情况访问权限」：把耗电归到正在前台使用的 App。
- 后台保活：ColorOS 请在「电池 → 应用耗电管理」允许自启动与后台运行。

详细的激活步骤、机型差异与常见问题见 [docs/使用说明.md](docs/使用说明.md)。

## 版本历史

| 版本 | 日期 | 主要变化 |
| --- | --- | --- |
| **v1.0.3** | 2026-12-06 | HTML 单文件导出、零掉帧换肤、5Hz 实时数据流与波形重做、Shizuku 远程进程优化、采样间隔联动排行、`day_stat` / `hour_stat` 增量表、Root 授权自动跳转、ETA 与功率精度 |
| v1.0.2 | 2026-12-06 | 修复 Shizuku 启动崩溃（补 `aidl` / `shared` classes.jar）、多核验证三路全部出数、电量严格跟随状态栏、4 秒常驻后台采样线程 |
| v1.0.1 | 2026-12-06 | 新增多核验证、修复 ColorOS 90%+ 显示 100%、修复排行图标不显示、排行筛选与动画重做、滚动掉帧 15.3% → 2.4% |
| v1.0.0 | 2026-12-05 | 首个公开版本 |

完整条目见 [CHANGELOG.md](CHANGELOG.md)。

## 从源码构建

不依赖 Gradle / AGP，直接用 Android SDK 命令行工具链（aapt2 → javac → d8 → zipalign → apksigner）：

```powershell
# 需要：JDK（17+）、Android SDK（platform android-36、build-tools 36.0.0）
pwsh -File .\build.ps1
# 产物：dist\电量检测系统-1.0.3.apk
```

> 构建脚本含中文，需用 PowerShell 7（`pwsh`）执行；Windows PowerShell 5.1 会按 ANSI 读取脚本导致解析失败。

自行准备签名密钥（仓库不包含任何签名材料）：

```bash
keytool -genkeypair -keystore tools/batteryscope.keystore -alias batteryscope \
  -keyalg RSA -keysize 2048 -validity 36500 \
  -storepass batteryscope -keypass batteryscope -dname "CN=BatteryScope"
```

说明：

- `aapt2` 无法解析含中文的目录名，`build.ps1` 会把 `app\` 与 `libs\` 复制到 `%TEMP%\bsbuild`（纯 ASCII 路径）构建，产物回拷到 `dist\`。
- Shizuku 依赖 `dev.rikka.shizuku:api:13.1.5`、`provider:13.1.5`、`aidl`、`shared`，已解出为 `libs\api-classes.jar`、`provider-classes.jar`、`aidl-classes.jar`、`shared-classes.jar`。

## 目录结构

```
电量检测系统/
├─ build.ps1                     手工构建脚本（aapt2 → javac → d8 → zipalign → apksigner）
├─ dist/                         本地构建输出（已 gitignore，正式包走 Releases）
├─ libs/                         Shizuku api / provider / aidl / shared classes.jar
├─ tools/                        本机签名材料（已 gitignore）
├─ app/
│  ├─ AndroidManifest.xml        权限、前台服务、Shizuku Provider、开机自启
│  ├─ res/                       图标（各密度 + 自适应）、字符串、颜色、样式
│  └─ src/com/batteryscope/app/
│     ├─ App C Prefs Ui Fmt Version
│     ├─ core/  Shell（Root/Shizuku 双通道）ShizukuBridge LiveStream RootManager
│     ├─ data/  Snap BatteryReader BsParser Db Repo StatsEngine PowerVerify HtmlExport
│     ├─ svc/   MonitorService（前台采样）BootReceiver OverlayCapsule（桌面胶囊）
│     └─ ui/    MainActivity Backdrop BackdropView Blur GlassCard RingGauge LiveChart
│               BarChart StackBar RankBar NavBar Chips Slide Shapes IconLoader Page
│               EmptyArt DashboardPage RankingPage DetailPage SettingsPage
└─ docs/                         使用说明、导出样例、截图、仓库横幅
```

代码规模：42 个 Java 文件、约 8,000 行，`minSdk 26` / `targetSdk 36`，包名 `com.batteryscope.app`，APK 414 KB。

## 已知限制

- 应用级耗电归因依赖系统 `batterystats`，未激活时只能统计总量与实时功耗。
- 数据从安装 / 激活后开始累积，历史窗口需要时间填充；1 秒采样下原始明细只保留 48 小时（日 / 小时汇总不受影响）。
- 部分机型（如 OPPO PELM00）框架回报的 `voltage` 为无效值，未激活时电压显示 `--`，激活后由 sysfs 提供准确值。
- 部分机型 sysfs 无 `cycle_count` 节点，详情页会显示「无该节点」。
- Shizuku 通道可以读 `sysfs` 与 `batterystats`，但写入类操作与部分受 SELinux 限制的节点仍只有 Root 能拿到。

## 路线图

- [ ] 排行支持按应用查看单日分时曲线
- [ ] 无激活场景下基于 `batterystats` 反推电压 / 电流估算
- [ ] 桌面小组件（Widget）形态的监控卡
- [ ] 按应用冻结 / 限制耗电的快捷入口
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

不必。免激活即可看实时电量、功率、温度与总损耗；Shizuku 提供无需 Root 的只读增强（含 sysfs 与 `batterystats`）；Root 下可执行的节点更多、限制更少。
</details>

<details>
<summary><b>三路功率为什么读数不一致？</b></summary>

A 是框架服务、B 是 sysfs 节点、C 是电荷计数器积分，采样口径与延迟都不同。界面会标注每路来源（直读 / 积分 / 静止）与两两偏差；插上涓流充电时瞬时值高于净值属正常，综合值取可信源中位数。
</details>

<details>
<summary><b>导出的 HTML 在哪里？</b></summary>

设置 →「数据」→ 导出 HTML，会写入「下载/电量检测导出/电量检测-日期-时分.html」，单个文件、离线可读。可先看 [导出样例](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html)。
</details>

<details>
<summary><b>ColorOS 安装被拦截怎么办？</b></summary>

系统会返回 `OPLUS_ADB_INSTALL_CANCEL`。可在手机上用文件管理器手动安装，或用上文 Root 通道的 `pm install` 命令。
</details>

## 隐私

应用**不申请网络权限**，不联网、不上传任何数据；全部读数与历史记录只写入本机 SQLite，可随时在设置中导出或清除。详见 [PRIVACY.md](PRIVACY.md)。

## 许可

代码以 [MIT License](LICENSE) 开源。第三方依赖 Shizuku（`dev.rikka.shizuku`）遵循其原始许可，仅以编译产物形式随构建使用。

<div align="center"><sub>如果这个项目对你有帮助，欢迎点一个 ⭐ Star</sub></div>
