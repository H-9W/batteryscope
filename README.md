<div align="center">
  <img src="docs/assets/banner.jpg" alt="电量检测系统 BatteryScope" width="100%" />
</div>

<div align="center">

<h3>电量检测系统 · BatteryScope</h3>

<p>纯 Java 的 Android 电量与功耗监测。两套互不干扰的测量路径同时算功率，一致就采纳，不一致就说清楚为什么。</p>

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![Java](https://img.shields.io/badge/Java-纯原生·零依赖-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![Offline](https://img.shields.io/badge/在线更新-只取%20Releases-0A7BBB?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**下载最新版**](../../releases/latest) &nbsp;·&nbsp; [使用说明](docs/使用说明.md) &nbsp;·&nbsp; [导出的报告长什么样](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html) &nbsp;·&nbsp; [更新记录](CHANGELOG.md) &nbsp;·&nbsp; [English](README_EN.md)

</div>

---

## 它解决什么问题

手机设置里的「耗电排行」给的是估算、百分比和模糊的档位；插上充电器，数字又停住不动。BatteryScope 换成另一套做法：持续采样真实的电流与电压，把功率算出来，再用一条完全独立的数据源去核对它。

两条路径的误差来源几乎不重叠 —— 一条怕坏帧、怕单位错位，另一条怕窗口太短、怕计数器跳格。两路同时说同一个数，才叫验证过；对不上时，界面会写明这是单源、轻微偏差还是两路分歧，而不是给一个看起来精确的假数字。

不需要 Root，也不需要 Shizuku：常规权限就够跑完整流程，Root 与 Shizuku 是可选增强。

## 界面预览

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/01-%E6%A6%82%E8%A7%88-%E6%B5%85%E8%89%B2.png" width="260" /><br /><sub><b>概览 · 浅色</b><br />环形表盘 + 实时功率 / 电压 / 温度</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/03-%E8%80%97%E7%94%B5%E6%8E%92%E8%A1%8C.png" width="260" /><br /><sub><b>耗电排行</b><br />窗口筛选 / 较上期涨跌 / 前三领奖台</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/04-%E7%94%B5%E6%B1%A0%E8%AF%A6%E6%83%85.png" width="260" /><br /><sub><b>电池详情</b><br />连续波形 · 读数来源 · 电池档案</sub></td>
  </tr>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/05-%E8%AE%BE%E7%BD%AE.png" width="260" /><br /><sub><b>设置</b><br />引擎状态 · 通道 · 采样与导出</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/09-%E4%BB%8A%E6%97%A5%E6%8D%9F%E8%80%97%E6%98%8E%E7%BB%86.png" width="260" /><br /><sub><b>今日损耗明细</b><br />二级页面：逐小时 / 对比 / 组件占比</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/10-%E5%A4%9A%E6%A0%B8%E9%AA%8C%E8%AF%81.png" width="260" /><br /><sub><b>四路交叉</b><br />四个通道读数 + 两两偏差</sub></td>
  </tr>
</table>

> 截图取自真机（小米 24069RA21C，HyperOS 3 / Android 16）。拍摄时设备一直插着 USB 电源，系统不累计放电量，所以损耗与排行呈 0 / 空态；拔掉充电器后会正常生成。截图定格在界面改版前，新页面的布局会有差异。

## 核心能力

| 分组 | 内容 |
| --- | --- |
| **双引擎测量** | 自研路径（瞬时电流 × 端电压，5Hz）与第三方路径（电荷计数器净流量稳健回归）同时运行，按 15% / 40% 两档判定一致性，采纳值带来源与「是否估算」标记 |
| **四路交叉** | 框架服务、sysfs 节点、电荷计数器长窗积分、同一计数器的短窗差分，四路两两比对，输出窗口、抖动与一致性评分；不足 24 秒只报「校准中」 |
| **单位判别** | 同一原始读数按 µA / mA 各算一次功率，用整机功率的物理合理带（亮屏 0.15–22 W、息屏 0.004–8 W、充电 0.3–130 W）决定哪个站得住，避免把 8 mA 待机读成 8 A |
| **概览** | 环形电量表盘、充放电状态、功率 / 电压 / 温度、预计可用时间，每个数字标注来源；主卡下另有「近一分钟」卡，给出最近 60 秒的平均 / 峰值 / 谷值功率与有效读数个数，坏帧不计入 |
| **今日损耗** | 今日损耗（mAh）、折算百分比、损耗速率（%/h）、24 小时分时柱图、屏幕 / 处理器 / 待机分项、按今日速率推算的剩余可用时间，逐小时可对账 |
| **耗电排行** | 1 / 7 / 15 / 30 天窗口，损耗最高与最少两个视角，全部 / 应用 / 系统筛选；总量卡带日均与「较上期 ↓/↑」，前三名单列领奖台，其余从第 4 名接续，可点进单应用明细 |
| **电池详情** | 三张纵排的独立曲线卡（功率 108dp / 电流 96dp / 电压 84dp，各带刻度与读数带，不再挤在一张图里切档）：每张是「名称 + 均值 + 当前大字」的读数带、两条极淡横虚线加基线的示波器底纹、三层发光描边；峰值明显高出一截才挂「峰 3.2 W」胶囊，底部纯文字时间轴 −2m / −1m / 现在；按住可回看 90 秒（气泡显示退后多久与那一刻的值，松手 3 秒归位）；描点前做 5 点滑动平均抹掉单帧毛刺，头部大字仍用最后一帧原始值 |
| **电池参数核对** | 容量健康度三路估算交叉核对（内核学习值、库仑计数、充电会话），与「系统状态」这一内核安全等级分开讲，不混为一谈 |
| **电池体检** | 容量 40 / 循环 20 / 充电温度 20 / 深度放电 20 四项加权打分，只给「有数据」的项计权重，读不到就整项不计、不补默认分；每项带原始数值与等级，配近 7 天放电柱图、近 30 天充电明细与按最低分项生成的具体建议；深放按每天记录到的最低电量判断，页面可随时「重新体检」，结论同时写进导出的 HTML |
| **充电记录** | 插上自动开、拔掉收尾：充入电量、时长、平均 / 峰值功率、最高最低温度、`%/h` 速度，近 30 天汇总，可翻完整列表 |
| **导出** | 单文件 HTML 报告（概览、逐小时、30 天柱图、组件占比、可搜索排行、充电记录、采样明细、数据质量、功率走势），另有 CSV 与 JSON；同一份报告可在应用内直接回看 |
| **备份与恢复** | 日 / 小时汇总、排行、组件占比、充电记录整份 JSON 导出，恢复时先清空这几张汇总表再导入，逐秒原始采样不受影响 |
| **电量提醒** | 放电掉到 20%（可改 15% / 25%）发一条通知，正文带「按当前电流估算还能用 X」，之后每再降 5% 才再提醒，插上电即停；充到 90% 提醒一次可以拔了，掉回 88% 以下才重新武装；走独立通知渠道，可单独静音 |
| **桌面** | 桌面快捷方式（标题随电量更新）、4×2 玻璃小组件、悬浮胶囊，三种放法；一键固定被 ROM 过滤时自动降级 |
| **界面** | 液态玻璃卡片与悬浮胶囊导航；设置首页只有三组可折叠（检测引擎 / 数据通道 / 采样与外观）加三行入口（电量提醒 / 数据与导出 / 关于与更新），每组标题行自带当前状态摘要，点开是底部弹出的独立页；十六种自绘矢量图标，不拿汉字当图标（不同机型字体回退会把字压扁）；配色固定浅色，不提供主题切换 |

## 双引擎：两套独立测量

```text
自研 SelfProvider          电池广播 / 5Hz 常驻采样 → 电流 × 端电压 → 瞬时功率
第三方 ThirdPartyProvider   系统电荷计数器 → 45 秒–8 分钟窗口内样本对的斜率中位数 → 净功率
                            ↓
                       Fusion 判定
                            ↓
                Meter 采纳值（来源 · 方法 · 是否估算 · 自评置信度）
```

- **为什么要两套**：自研路径怕坏帧与单位错位，第三方路径怕窗口太短与计数器跳格，两者的失效条件不一样。只用一个数时，错了没人发现；两套同时跑，才有可能当场发现「这条曲线不对劲」。
- **第三方不多读一个字节**：只吃系统原始口径（电荷计数器 + 广播电压），刻意不复用自研的单位判定与滤波。后台每 4 秒也喂一帧，45–90 秒窗口自己铺满；窗口铺满而计数器确实不动时给「0 mW · 电荷净流量 0」（满电静置就是这种），而不是空着 —— 但它绝不回退到系统瞬时电流，否则两边读的是同一个数，会假装成「双源一致」，那是最坏的假验证。
- **融合规则写死**：功率差 ≤15% 判「双源一致」取两路均值；15–40% 判「轻微偏差」，采纳自评更高的一路；超过 40% 判「两路分歧」，照旧给数但把常见原因写出来（ROM 电流单位错、充电时输入侧与电池侧口径不同、计数器跳格）。只有一路有效时如实标「单源」。
- **可关、可切**：设置里能关掉双引擎，也能指定主显示引擎（自动 / 自研优先 / 第三方优先），切换即重算。

```mermaid
flowchart LR
  B["电池广播<br/>BatteryManager"] --> S["SelfProvider<br/>瞬时电流 × 端电压"]
  X["Root / Shizuku / sysfs<br/>5Hz 常驻采样"] --> S
  B --> T["ThirdPartyProvider<br/>电荷计数器 Theil–Sen 斜率"]
  S --> F["Fusion<br/>一致取均值 · 偏差取自评高者 · 分歧写明原因"]
  T --> F
  F --> M["Meter<br/>采纳值 + 来源 + 是否估算"]
  M --> UI["概览 · 详情 · 设置"]
  M --> DB[("SQLite<br/>采样 / 日汇总 / 时汇总")]
  DB --> R["排行 · 损耗 · 健康度"]
  DB --> E["导出 HTML · CSV · JSON"]
  DB --> C["充电记录"]
  DB --> W["桌面小组件 · 悬浮胶囊"]
```

## 数据从哪来

- **电量**：以系统状态栏广播的 `level / scale` 为准；部分 ROM 的 `BATTERY_PROPERTY_CAPACITY` 会长期回报 100，只作缺失时兜底。
- **损耗**：优先 `charge_counter` 差值（µAh → mAh），没有该节点时按电流积分；充电时不累计放电量，所以损耗与排行在插电期间会停住。
- **功率**：`P = U × I`，取最近 3 秒均值；电流单位由物理合理带判定，不靠单一阈值猜。
- **应用归因**：激活后解析 `batterystats`，按 UID 差分估算；常规模式下按「使用情况访问」的前台时长，把实测总损耗按比例分摊，分摊总和恒等于总损耗，剩余部分单列「系统与待机」。
- **健康度**：三路独立估算 —— 内核学习的满充容量 ÷ 设计容量、库仑计数 ÷ 当前百分比、历史充电会话「充入量 ÷ 涨幅」。两两偏差 ≤15% 记为一致，并给出高 / 中 / 低可信度。系统 `health` 是安全等级，与「还能装多少电」不是一回事，界面分开显示。
- **单位与量程兜底**：充电态整机功率不可能只有几十毫瓦，低于 50 mW 一律不显示；单路读数超过 25 W（充电 130 W）视为量化跳变或单位错位，该路留空。

## 设计与实现

- **液态玻璃**：卡片采样背景的 1/8 分辨率高斯模糊副本作 `BitmapShader`，`CLAMP` 采样保证滚动时玻璃不错位、不出灰块；背景按固定强度重建，尺寸变化才重算。
- **单一配色**：固定浅色主题，换肤流水线与揭示动画已下线，不参与任何界面流程，场景更少、更不容易崩。
- **悬浮导航与跟手切换**：底部圆角胶囊导航，选中态高亮；分段选择器与导航栏都支持按住滑动，高亮块跟手、松手吸附最近一项，轻点同样生效。
- **连续实时流**：常驻进程（Root `su -c` 循环 / Shizuku 远程进程）5Hz 直读 `current_now / voltage_now`，环形缓冲保留最近 3 分钟；断档 2.4 秒后用框架读数补齐，7 秒无样本强制重连，波形因此是一条曲线而不是几段。
- **绝对时间对齐**：采样按整秒边界对齐（1 秒 / 5 秒 / 10 秒 / 1 分钟），实测抖动 ≤ 2 ms。
- **通知栏如实反映状态**：标题写明「充电中 / 放电中 / 已充满」，展开后是电压、电流、数据源（是否估算）与当前采样间隔；5 Hz 刷新时文字相同就不重设，状态胶囊只在状态真的变化时重建一次。
- **只读命令闸门**：Root / Shizuku 命令统一过白名单 —— 只放行 `2>/dev/null` 一种重定向，按词拦截写入类命令，管道只允许接 `head / tail / grep / wc / sort / awk / cut / tr`，命令体必须落在 `/sys/`、`/proc/`、`id`、`dumpsys` 上；被拦次数可查。
- **零依赖体积**：不使用 AndroidX / Material，全部框架原生 View 自绘，APK 只有几百 KB。

## 快速开始

**环境要求**：Android 8.0+（API 26），适配 MIUI / HyperOS、ColorOS / realme UI、OriginOS、HarmonyOS（安卓兼容）与原生 AOSP。

**1. 安装**

从 [Releases](../../releases/latest) 下载 APK，用文件管理器直接安装（ColorOS / OriginOS 需允许「安装未知应用」）。ColorOS 会拦截普通 `adb install`（`OPLUS_ADB_INSTALL_CANCEL`），可以走 Root 通道：

```bash
adb push BatteryScope.apk /data/local/tmp/bs.apk
adb shell "su -c 'pm install -r -d --user 0 /data/local/tmp/bs.apk'"
```

**2. 三档能力**

| 通道 | 怎么开 | 能拿到什么 |
| --- | --- | --- |
| **常规模式**（默认） | 直接安装 | 实时功率 / 电压 / 温度、总损耗、充电记录、导出；无电流时用计数器反推，无有效电压时按电量曲线估算并标「≈」 |
| **Shizuku**（免 Root） | 装 Shizuku 并启动服务，应用内授权 | 上面全部 + `sysfs` 明细、`batterystats` 应用级归因，远程进程只读 |
| **Root** | Magisk / KernelSU / APatch 允许 `su` | 上面全部，节点与权限最全；未授权时点「检测并激活」会跳到对应管理器的超级用户页 |

**3. 可选权限**

「使用情况访问权限」用于把耗电归到前台正在用的 App；后台保活建议允许自启动与后台运行（ColorOS：电池 → 应用耗电管理）。详细的激活步骤与机型差异见 [docs/使用说明.md](docs/使用说明.md)。

**4. 在线更新**

装好之后不用再回浏览器找仓库：应用启动后会静默比对一次 GitHub 上的最新正式版（6 小时最多一次，可在「设置 → 关于与更新」里关掉）。发现比本机新，就弹出「发现新版本 vX」一页，摆出当前版本 → 最新版本、包名、安装包体积与 Release 的更新说明；点「立即更新」当场下载并显示百分比，下完直接打开系统安装界面。

- 下载完先验三道：字节数要和 Release 记录的一致、包名必须是 `com.batteryscope.app`、`versionName` 必须是 Release 标的那个版本；任一条不符就删掉文件并说明原因，绝不把来路不明的包递给安装器。
- 首次更新需要允许本应用「安装未知应用」，页面里会就地给入口。
- 包下好了但系统安装界面被你关掉也不亏：再打开更新页，页脚直接是「立即安装」，按包名、版本与字节数重新核对过才给装。
- 「跳过这个版本」写进本地记录，之后不再为它弹窗；「以后再说」只关这一次。跳过的版本在设置页单独列一行，点一下就能恢复提醒。

## 从源码构建

不依赖 Gradle / AGP，直接用 Android SDK 命令行工具链（aapt2 → javac → d8 → zipalign → apksigner）：

```powershell
# 需要：JDK 17+、Android SDK（platform android-36、build-tools 36.0.0）
pwsh -File .\build.ps1
# 产物：dist\电量检测系统-<版本>.apk
```

> 构建脚本含中文，需用 PowerShell 7（`pwsh`）执行；Windows PowerShell 5.1 会按 ANSI 读取脚本导致解析失败。

自行准备签名密钥（仓库不包含任何签名材料）：

```bash
keytool -genkeypair -keystore tools/batteryscope.keystore -alias batteryscope \
  -keyalg RSA -keysize 2048 -validity 36500 \
  -storepass batteryscope -keypass batteryscope -dname "CN=BatteryScope"
```

- `aapt2` 无法解析含中文的目录名，`build.ps1` 会把 `app\` 与 `libs\` 复制到 `%TEMP%\bsbuild`（纯 ASCII 路径）构建，产物回拷到 `dist\`。
- Shizuku 依赖 `dev.rikka.shizuku:api` / `provider` / `aidl` / `shared`，已解出为 `libs\*-classes.jar`。

## 目录结构

```
电量检测系统/
├─ build.ps1                     手工构建脚本（aapt2 → javac → d8 → zipalign → apksigner）
├─ dist/                         本地构建输出（已 gitignore，正式包走 Releases）
├─ libs/                         Shizuku api / provider / aidl / shared classes.jar
├─ tools/                        本机签名材料（已 gitignore）
├─ app/
│  ├─ AndroidManifest.xml        权限、前台服务、Shizuku Provider、开机自启、小组件 Provider
│  ├─ res/                       图标、字符串、颜色、样式、小组件布局与预览图
│  └─ src/com/batteryscope/app/
│     ├─ App  C  Prefs  Ui  Fmt  Version
│     ├─ core/    Shell（Root / Shizuku 双通道 + 只读闸门）  ShizukuBridge
│     │           LiveStream（5Hz 常驻采样）  RootManager
│     ├─ engine/  Meter（统一读数）  Provider（引擎接口）
│     │           SelfProvider（瞬时路径）  ThirdPartyProvider（电荷积分）
│     │           Fusion（双源判定）  EngineHub（调度 + 缓存 + 主引擎偏好）
│     ├─ data/    BatteryReader  Units  BsParser  Snap  Db  Repo
│     │           StatsEngine  PowerVerify  BaseUsage  Aid  BatteryAudit
│     │           ChargeTracker  Backup  HtmlExport  DataExport
│     ├─ svc/     MonitorService（前台采样）  BootReceiver
│     │           OverlayCapsule（悬浮胶囊）  WidgetProvider  WidgetPush  PinShortcut
│     ├─ update/  Updater（比对 Releases / 下载 / 三道校验 / 拉起安装）
│     │           ApkProvider（只读缓存包，给安装器授权读）
│     └─ ui/      MainActivity  Page  Backdrop  Blur  GlassCard  RingGauge  LiveChart
│                 BarChart  StackBar  RankBar  NavBar  Chips  Sheet  Slide  Shapes
│                 SettingRow  BatteryInfoCard  IconLoader  Glyph  HtmlViewer  UpdateSheet
│                 DataGuide  DashboardPage  RankingPage  DetailPage  SettingsPage  ExportPage
└─ docs/                         使用说明、导出样例、截图、仓库横幅
```

## 常见问题

<details>
<summary><b>必须 Root 吗？</b></summary>

不必。常规模式就能看实时电量、功率、温度、总损耗、充电记录与导出报告；Shizuku 提供免 Root 的只读增强；Root 只是能读的节点更多、限制更少。
</details>

<details>
<summary><b>为什么今日损耗显示 0 mAh？</b></summary>

设备在充电时系统不累计放电量，损耗与排行会停住；拔掉充电器后自动开始累积。刚安装的前几分钟也属于数据还没攒够。
</details>

<details>
<summary><b>两路引擎读数不一致，是 bug 吗？</b></summary>

不一定。功率差在 15% 以内属正常一致区间；15–40% 常见于充电时（输入侧与电池侧口径不同）或计数器跳格；超过 40% 且持续，界面会标「两路分歧」并列出常见原因，可对照四路交叉页看哪一路在飘。
</details>

<details>
<summary><b>导出的报告在哪里？</b></summary>

设置 →「数据与导出」→「导出数据」，写入「下载/电量检测导出/」，支持 HTML / CSV / JSON，单个文件、离线可读；同一页还能在应用内直接回看上一条报告。可以先看 [导出样例](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html)。
</details>

<details>
<summary><b>桌面小组件固定不上怎么办？</b></summary>

部分 ROM（实测 HyperOS 3）的「添加小部件」入口只展示应用商店的部件画廊，第三方 provider 进不去，会返回伪成功。应用会自动降级为桌面快捷方式（图标标题随电量更新），也可从「放到桌面」页按三种放法手动添加。
</details>

## 已知限制

- 在线更新要能访问 GitHub：完全没网（例如只开了 USB 调试没连 Wi-Fi）时会提示「连不上 GitHub」，可在设置页「检查更新」重试，失败页里也留了仓库入口。
- 应用级耗电归因依赖系统 `batterystats`；未激活时只能给出总量与实时功耗，或按前台时长估算分摊。
- 备份不含逐秒原始采样（两天十几万行，信息已在日 / 小时汇总里）。
- 部分机型的框架 `voltage` 为无效值，未激活时电压显示「--」；部分机型 sysfs 没有 `cycle_count`，详情页会写明「无该节点」。
- 1 秒采样下原始明细只保留 48 小时，日 / 小时汇总不受影响。
- Shizuku 能读 `sysfs` 与 `batterystats`，但写入类操作与部分受 SELinux 限制的节点仍只有 Root 能拿到。

## 隐私

应用只用一条网络连接：向本仓库的 GitHub Releases 取「最新正式版」的信息、并在你点「立即更新」后下载那个安装包。读数、应用列表、充电记录一律不上传，全部只写入本机 SQLite，可随时导出或清除；除此之外不发起任何网络请求。详见 [PRIVACY.md](PRIVACY.md)。

## 许可

代码以 [MIT License](LICENSE) 开源。第三方依赖 Shizuku（`dev.rikka.shizuku`）遵循其原始许可，仅以编译产物形式随构建使用。

<div align="center"><sub>如果这个项目对你有帮助，欢迎点一个 ⭐ Star</sub></div>
