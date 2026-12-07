<div align="center">
  <img src="docs/assets/banner.jpg" alt="电量检测系统 BatteryScope" width="100%" />
</div>

<div align="center">

<h3>电量检测系统 · BatteryScope</h3>

<p>纯 Java 编写的 Android 电量 / 功耗监测工具。全中文界面，融 ColorOS 15 的柔和底色与 ColorOS 16 的液态玻璃，Root 与 Shizuku 双通道激活。</p>

![Version](https://img.shields.io/badge/version-1.2.6-2EA043?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![targetSdk](https://img.shields.io/badge/targetSdk-36-4285F4?style=flat-square)
![Java](https://img.shields.io/badge/Java-13.8k%20lines-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![Size](https://img.shields.io/badge/APK-519%20KB-7C3AED?style=flat-square)
![Deps](https://img.shields.io/badge/deps-none-6B7280?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**下载 APK**](../../releases/latest) &nbsp;·&nbsp; [使用说明](docs/使用说明.md) &nbsp;·&nbsp; [导出样例](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html) &nbsp;·&nbsp; [English](README_EN.md) &nbsp;·&nbsp; [问题反馈](../../issues)

</div>

---

## 界面预览

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/01-%E6%A6%82%E8%A7%88-%E6%B5%85%E8%89%B2.png" width="260" /><br /><sub><b>概览 · 浅色</b><br />环形表盘 + 实时功率 / 电压 / 温度</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/03-%E8%80%97%E7%94%B5%E6%8E%92%E8%A1%8C.png" width="260" /><br /><sub><b>耗电排行</b><br />窗口筛选 / 占比条 / 单应用明细入口</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/04-%E7%94%B5%E6%B1%A0%E8%AF%A6%E6%83%85.png" width="260" /><br /><sub><b>电池详情</b><br />连续实时波形与电池健康度</sub></td>
  </tr>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/05-%E8%AE%BE%E7%BD%AE.png" width="260" /><br /><sub><b>设置 · 关于</b><br />GitHub 入口 + 当前版本信息</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/09-%E4%BB%8A%E6%97%A5%E6%8D%9F%E8%80%97%E6%98%8E%E7%BB%86.png" width="260" /><br /><sub><b>今日损耗明细</b><br />二级页面：逐小时 / 对比 / 组件占比</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/10-%E5%A4%9A%E6%A0%B8%E9%AA%8C%E8%AF%81.png" width="260" /><br /><sub><b>多核验证</b><br />四路读数 + 6 组两两偏差</sub></td>
  </tr>
</table>

> 截图为真机实拍（小米 24069RA21C，HyperOS 3 / Android 16）。拍摄时设备长期插着 USB 电源，系统不累计放电量，所以损耗与排行是 0 / 空态 —— 拔掉充电器后排行会自动生成。`07` / `08` 两张充电记录截图是 1.1.2 界面验证时写入的示例记录，仅作历史参照。`06-版本历史` 也按当前版本只展示当前版本的增量。截图为 1.1.3 界面；1.2 新增的「放到桌面」「电池数据核对」「这些数字是怎么来的」，以及 1.2.1 的「导出数据 / 报告预览」需在下次真机复验时补拍（本次已在真机走通链路，未整理成图）。

## 它能做什么

| 模块 | 内容 |
| --- | --- |
| **概览** | 环形电量表盘、充放电状态、功率（W）、电压（V）、温度（℃）、预计可用时间、数据来源标识 |
| **今日损耗** | 今日损耗（mAh）、折算电量百分比、损耗速率（%/h）、24 小时分时柱图、屏幕 / 处理器 / 待机分项 |
| **耗电排行** | 1 / 7 / 15 / 30 天窗口，损耗最高与损耗最少两个视角，全部 / 应用 / 系统筛选，冠军卡 + 完整列表 + 占比条 |
| **电池详情** | 功率 / 电流 / 电压**实时波形**（5Hz 连续滚动，横轴贴住当前时刻）、峰值与均值；电池信息按真机读数逐项列出：实时电压 / 电流 / 温度、当前电量、满充容量、设计容量、容量健康度、系统状态、循环次数、电池技术、电池状态；下接「电池数据核对」三路算容量 |
| **充电记录** | 插上电源自动开始、拔掉收尾：单次的充入电量、时长、平均 / 峰值功率、最高与最低温度，以及近 30 天的次数、累计充入、平均时长；超过 6 条时可「查看全部」翻完整列表 |
| **备份与恢复** | 日 / 小时汇总、应用排行、组件占比、充电记录整份导出为 JSON（存「下载/电量检测导出/」），恢复时先清空这几张汇总表再整份导入 |
| **桌面小组件** | 4×2 横向玻璃卡：圆环电量 + 状态胶囊 + 功率 / 温度；与应用同一套配色，点按直达应用，前台服务运行时每 30 秒刷新 |
| **多核验证** | A 框架服务、B 系统节点、C 电荷积分长窗、D 短窗差分四路功率交叉校验，6 组两两偏差 + 每路窗口 / 抖动 + 加权一致性评分；采集不足 24 秒只显示「校准中 · 已采集 x 秒」，稳定后才给分数；点开是完整交叉矩阵，默认开启 |
| **二级页面** | 确认、小组件预览、全部充电记录、交叉矩阵、单应用明细、单次充电都是盖在主页上的整屏页面：同样的光斑背景与玻璃卡片，顶部返回，横向滑入 + 卡片逐条浮起 |
| **导出数据** | 设置里的二级页：先列出报告包含什么（应用数、充电条数、采样总数），再一键导出单个自包含 HTML（概览、今日逐小时、30 天柱图、组件占比、可搜索排行、充电记录、采样明细折叠），存到「下载/电量检测导出/」；导出的同时留一份应用内副本，「上一次报告」里可直接打开三级预览页（WebView，不跳系统浏览器）、也可清除记录 |
| **主题切换** | 以点击位置为圆心的圆形揭示：旧界面从手指底下被新主题扩散覆盖，深浅两套配色即时重建、滚动位置不丢 |
| **数据说明页** | 「这些数字是怎么来的」：30 秒版先讲四路是什么，再逐路给「从哪来 / 强在哪 / 弱在哪」，附「什么时候看哪一路」、电池参数白话、数据来源与三项自检；设置页与多核页都有入口 |
| **放到桌面** | 三种放法：桌面快捷方式（图标文字随电量更新）、4×2 系统小部件、悬浮胶囊；页面先显示当前有几件、图标是否已固定，并提供「刷新图标标题 / 立即刷新小组件」 |
| **设置** | 数据通道、采样间隔（1 秒 / 5 秒 / 10 秒 / 1 分钟）、深浅主题、桌面悬浮胶囊、放到桌面、使用情况访问权限、导出数据、备份 / 恢复、清空充电记录、白话版统计口径、多核验证开关、GitHub 仓库入口 |

## 设计细节

- **液态玻璃卡片**：卡片实时采样背景的 1/8 分辨率高斯模糊副本作为 `BitmapShader`，`CLAMP` 采样保证列表滚动时玻璃不错位、不出现灰块。
- **悬浮玻璃导航栏**：底部圆角胶囊 + 选中态高亮；分段选择器（采样间隔、1/7/15/30 天、损耗最高 / 最少）与导航栏均支持**按住滑动**切换，高亮块跟手、松手吸附最近一项，轻点同样生效。
- **零掉帧换肤**：深浅主题切换拆成「快照 → 换色 → 重建」三帧流水线，重建帧被静态蒙版完全盖住；1.1.3 起换肤蒙版改为以点击位置为圆心的圆形揭示（`Path.op(circle, DIFFERENCE)` 反相裁切，460 ms 扩散 + accent 描边淡出），滚动位置保持不变。
- **绝对时间对齐采样**：1 秒 / 5 秒 / 10 秒 / 1 分钟按整秒边界对齐，实测抖动 ≤ 2 ms。
- **实时数据流**：一条常驻进程（Root `su -c` 循环 / Shizuku 远程进程）以 5Hz 直读 `current_now / voltage_now`，环形缓冲保存最近 3 分钟，波形、功率、ETA 与验证面板共用同一份数据。通道由前台服务 `pin()` 常驻持有，切页 / 退后台不再销毁会话；补齐线程在断档 2.4 秒后用框架读数续上，7 秒无新样本强制重连，波形因此是一条连续曲线而不是几段。
- **多核验证**：A 取 `BatteryManager.CURRENT_NOW` × 框架电压（30 秒均值，电流失真时退化为框架电荷计数器积分），B 取 `sysfs current_now` × `voltage_now`（12 帧均值），C 取 `charge_counter` 的长窗线性回归（360–600 秒），D 取同一个电荷计数器最近 60–90 秒的短窗差分；瞬时组（A/B）按抖动加权平均（跳得厉害的一路权重更低），净值组（C/D）单独平均，再输出 6 组两两偏差、每路窗口与抖动、加权一致性评分。满电静置时输出 `IDLE 0 mW` 而非「数据不足」；采集不足 6 帧（≈24 秒）时只报「校准中」不给分数，历史不足 45 秒另扣一档可信度。
- **电量口径**：电量与状态以系统状态栏广播的 `level / scale` 为准；ColorOS 的 `BATTERY_PROPERTY_CAPACITY` 可能长期回报 100，仅作缺失时兜底。
- **容量健康度三路核对**（1.2）：① `charge_full ÷ charge_full_design`（内核学习值，比值须落在 50%–125% 才采用）；② `charge_counter ÷ 当前电量%`（只在 20%–90% 之间采用，并明确标注「计数器会漂」）；③ 历史充电会话 `充入 mAh ÷ 涨了几个百分点`（只取 `done`、充入 ≥300 mAh、涨幅 ≥10 个点的记录）。三路两两偏差 ≤15% 记为一致，输出「高 / 中 / 低」可信度与白话结论。**系统 `health` 是安全等级**（Good = 充电安全），与「还能装多少电」不是同一件事，所以详情页把它单独命名为「系统状态」，与「容量健康度」并列展示。
- **桌面快捷方式兜底**（1.2）：`ShortcutManager` 注册一条动态快捷方式，标题随电量刷新（「电量 56%」），用 `requestPinShortcut` 请求固定。HyperOS / MIUI 的「添加小部件」入口只展示应用商店推荐画廊、第三方 provider 进不去，所以小部件一键添加失败后自动改走这条系统级路径。
- **桌面悬浮胶囊**：显示电量 / 功率 / 温度，可拖动，点击进入应用，应用在前台时自动隐藏避免遮挡。
- **充电会话**：以系统「是否接着电源」为判据，插上自动开一条记录，拔掉收尾；充入电量优先取电荷计数器差值（没有该节点时按电流积分），峰值取最近 7 帧功率的**中位数**，避免系统偶发的一两帧电流毛刺被当成几十瓦；超过 30 W 且高于该次均值 3 倍的读数按「没测到」处理，升级时也会把历史里的异常峰值一并抹平；服务被杀或重启后用 `done=0` 的记录接着补完，不会把一次充电拆成两段。1.1.3 起额外记录电源类型（`EXTRA_PLUGGED`）与时间加权平均电压，详情页按 `%/h` 显示充入速度。
- **桌面小组件**：`RemoteViews` + 画布自绘圆环位图（270° 弧、按电量取色），1.1.3 改为 4×2 横向玻璃卡（状态胶囊 + 功率 / 温度 + 脚注），深浅两套背景跟随主题；前台服务在采样时按 30 秒节流刷新，不必等系统 30 分钟的默认节拍。
- **备份与恢复**：整份 JSON（`schema=2`，含日 / 小时汇总、排行、组件占比、充电记录与偏好，充电记录带电源类型与平均电压），写入 `MediaStore` 的「下载」目录；恢复前校验 `app` 与 `schema`，在事务里清空这几张表再整份导入，逐秒原始采样不受影响，旧版 `schema=1` 的备份也能导入。
- **零依赖体积**：不使用 AndroidX / Material，全部框架原生 View 自绘，APK 仅 519 KB。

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
  DB --> PV["PowerVerify<br/>A/B/C/D 四路校验"]
  DB --> H["HtmlExport<br/>单文件报告"]
  DB --> CT["ChargeTracker<br/>充电会话"]
  DB --> BK["Backup<br/>JSON 导出 / 恢复"]
  DB --> U["概览 · 排行 · 详情 · 设置"]
  PV --> U
  LS --> O["悬浮胶囊 OverlayCapsule"]
  CT --> WP["WidgetPush<br/>桌面小组件"]
```

1. **实时读数**：`ACTION_BATTERY_CHANGED` + `BatteryManager`，免激活即可用。
2. **激活后增强**：Root 读 `sysfs`（`/sys/class/power_supply/battery|bms|primary|Battery|maxfg`）；Shizuku 走 `IShizukuService.newProcess` 起的远程进程（`grep` 在系统侧完成，只回传需要的几十行）。实时数据由常驻进程流式送出，其余读数复用 75 秒缓存。
3. **总量损耗**：优先 `charge_counter` 差值（µAh → mAh），无该节点时按电流积分。
4. **功率**：`P = U × I`（mW），电流单位按「两种单位各算一次功率、看哪个落在物理合理带」双向判定（1.2.6 起，`data/Units.java`）；展示取最近 3 秒均值。
5. **应用归因**：按采样间隔解析 `dumpsys batterystats -c`（1 秒间隔约每 5 秒一次，dump 本身有 200~400 ms 系统开销），按 UID 差分估算耗电，按天累计进 `drain_daily`；日 / 小时汇总走 `day_stat` / `hour_stat` 增量表。
6. **容量健康度**：三路独立估算交叉核对 —— `charge_full / charge_full_design`（主判据，需激活）、「库仑计数 ÷ 当前百分比」（参考，会漂）、历史充电会话「充入量 ÷ 涨幅」（需有完整记录）；详情页「电池数据核对」把三路结果与可信度一起摊开。
7. **充电记录**：插拔状态变化开 / 收一条 `charge` 行，采样时累计充入电量与时间加权平均功率、温度极值；单次超过 10 小时按截断处理。
8. **小组件 / 桌面图标刷新**：前台服务每次采样顺带检查，距上次推送 ≥ 30 秒就重建一次 `RemoteViews`；小组件自身也有 30 分钟的系统兜底更新。已固定桌面快捷方式时同时刷新它的标题文字（`ShortcutManager.updateShortcuts`）。
9. **导出**（1.2.1 起为 HTML，1.2.6 起三种格式）：`HtmlExport.write` 写自包含 HTML 报告，同时在 `filesDir` 留一份**字节完全相同**的副本供应用内 `WebView` 预览；`DataExport` 另外提供 CSV（UTF-8 BOM，一行一条采样）与 JSON（结构化汇总 + 明细）。三者都落在「下载/电量检测导出/」，文件名带日期时间，互不覆盖。「清除记录」只删预览副本与三个 `Prefs` 键，下载目录里导出的文件不动。
10. **背景玻璃**（1.2.2）：按需求移除模糊强度滑杆与偏好项，背景统一按 `Backdrop.FIXED_STRENGTH = 0.55` 重建（1/8 分辨率 + 三次盒式模糊，约 26px 视觉半径），换主题或尺寸变化时重算。

## 下载

| 版本 | 日期 | APK | 大小 | 本次要点 |
| --- | --- | --- | --- | --- |
| **v1.2.6**（最新） | 2026-12-07 | [BatteryScope-1.2.6.apk](../../releases/download/v1.2.6/BatteryScope-1.2.6.apk) | 519 KB | 修掉「功率 / 电流 / 电压一直不动」与「一直很高 / 很低」：电流单位改为按功率物理合理带双向判定（旧规则「小于 20000 就当 mA」会把待机 8 mA 放大成 8 A）、旧电流缓存超过 15 秒作废、反推窗口从 96 秒拉到 10 分钟、常规模式电压引入负载压降；四路校验改成取互相吻合的最大一组再平均，功率低于 / 高于物理限值直接判坏帧；导出新增 CSV 与 JSON，HTML 报告加「数据质量」与功率走势图；采样表补记电源类型与估算标记 |
| v1.2.5 | 2026-12-06 | [BatteryScope-1.2.5.apk](../../releases/download/v1.2.5/BatteryScope-1.2.5.apk) | 511 KB | 多核验证默认开启并更严格：四路互校，任两路吻合才算通过，只有一路有数时明确标「单源 · 未交叉验证」；电荷计数器按格跳的机型不再把量化台阶算成好几瓦的假功率；常规模式电压用实测值自校准并做温度补偿、电流反推加平滑；内置系统 UID 名称表，无名 UID 不再显示成「UID 1002」；Root / Shizuku 命令加只读白名单闸门 |
| v1.2.4 | 2026-12-06 | [BatteryScope-1.2.4.apk](../../releases/download/v1.2.4/BatteryScope-1.2.4.apk) | 507 KB | 常规模式补齐应用排行：给一次「使用情况访问」就按前台时长把实测总损耗分摊到各应用，分摊总和严格等于总损耗；Root / Shizuku 随时可叠加并自动切换成 UID 级真值；新增「系统与待机」行与「锁定常规模式」开关 |
| v1.2.3 | 2026-12-06 | [BatteryScope-1.2.3.apk](../../releases/download/v1.2.3/BatteryScope-1.2.3.apk) | 507 KB | 常规模式：不 Root、不装 Shizuku，只给系统正常授权也能完整跑；框架没有电流时用电荷计数器反推、没有有效电压时按电量曲线估算并标「≈」；设置里常规模式成为默认，新增后台保活一键白名单；无 Root 时健康度走两路估算 |
| v1.2.2 | 2026-12-06 | [BatteryScope-1.2.2.apk](../../releases/download/v1.2.2/BatteryScope-1.2.2.apk) | 503 KB | 全厂商适配：电池节点改为「常见目录 + 整目录扫描」，电压/电流/温度/容量支持多套命名，容量与循环从 bms 补读，Root 超时自动重试；厂商保活提示覆盖三星、魅族、红魔/努比亚、摩托罗拉、索尼、华硕、联想、中兴、传音、Pixel、Nothing；按需求移除「玻璃模糊强度」设置与相关文案 |
| v1.2.1 | 2026-12-06 | [BatteryScope-1.2.1.apk](../../releases/download/v1.2.1/BatteryScope-1.2.1.apk) | 503 KB | 设置新增「导出数据」二级页（报告内容 / 导出 HTML / 上次报告应用内预览与清除）、「这些数字是怎么来的」整页重排、多核验证加进度条与读法、详情页去掉重复小时图、模糊滑杆真正生效、桌面部件/图标状态与刷新入口 |
| v1.2 | 2026-12-06 | [BatteryScope-1.2.apk](../../releases/download/v1.2/BatteryScope-1.2.apk) | 495 KB | 桌面终于能放上去（快捷方式 / 小部件 / 胶囊三选一）、电池数据三路核对、健康度与系统状态分开讲、新增白话说明页、多核验证显示校准进度、今日损耗对账、统计口径改大白话 |
| v1.1.3 | 2026-12-06 | [BatteryScope-1.1.3.apk](../../releases/download/v1.1.3/BatteryScope-1.1.3.apk) | 487 KB | 全部弹窗改二级页面、实时波形连成一条、多核验证扩到四路、GitHub 入口、小组件重做与添加引导、主题圆形揭示、充电记录与数据升级 |
| v1.1.2 | 2026-12-06 | [BatteryScope-1.1.2.apk](../../releases/download/v1.1.2/BatteryScope-1.1.2.apk) | 458 KB | 修正历史充电峰值、「查看全部 N 条充电记录」、清空充电记录、小组件充电文案、备份文件名精确到秒 |
| v1.0.3 | 2026-12-06 | [BatteryScope-1.0.3.apk](../../releases/download/v1.0.3/BatteryScope-1.0.3.apk) | 414 KB | HTML 单文件报告、5Hz 实时波形、零掉帧换肤、Shizuku 远程进程 |
| v1.0.0 | 2026-12-05 | [BatteryScope-1.0.0.apk](../../releases/download/v1.0.0/BatteryScope-1.0.0.apk) | 374 KB | 首个公开版本 |

> 发布新版本时在上表追加一行，已有行保留不改动。v1.1.1 为内部迭代版本，未单独发布安装包。

## 快速开始

**环境要求**：Android 8.0+（API 26），适配 MIUI / HyperOS、ColorOS / realme UI、OriginOS、HarmonyOS（安卓兼容）、原生 AOSP。

**1. 安装**

从上方下载表取 `BatteryScope-1.2.6.apk`（或走 [Releases](../../releases/latest) 取最新版），用文件管理器直接安装（ColorOS / OriginOS 需允许「安装未知应用」）。

ADB 安装注意：ColorOS 会拦截普通 `adb install`（`OPLUS_ADB_INSTALL_CANCEL`），可用 Root 通道：

```bash
adb push BatteryScope-1.2.6.apk /data/local/tmp/bs.apk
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
| **v1.2.6** | 2026-12-07 | 修复三个通道（Root / Shizuku / 常规）下功率、电流、电压「一直不动」与「一直很高 / 很低」。根因与改法：①电流单位判定从单向规则改为双向物理校验 —— 新增 `data/Units.java`，同一个原始值按 µA / mA 各算一次功率，用「整机功率物理合理带」（亮屏 0.15–22 W、息屏 0.004–8 W、充电 0.3–130 W）判断哪个站得住脚，两种都说得通时沿用该通道上次的结论并带 5 分钟时效，两条硬边界（≥20000 必为 µA、<100 必为 mA）兜底；`LiveStream.parse` / `FrameworkSampler` / `Shell.readSysfs` / `BatteryReader` 全部改走它，并给 LiveStream 脚本加读 `status`，判单位时才知道是不是在充电。②电流卡死：`cachedUa` 原来无时效且无条件赋值，某帧拿不到电流就无限期沿用，现在带 `cachedUaAt`，超过 15 秒作废；`estimateCurrentUa` 改为扫描 20 秒–10 分钟整段历史，挑「差值够一格且距现在最近」的样本，门槛用 `stepUah()`（相邻样本差中位数）动态取；`pushCc` 加 1.5 秒去重、`H_N` 24→160（窗口 96 秒→10 分钟），OPPO 那种一格 5 mAh 的机型才等得到变化。③电压：`estimateVoltMv` 增加负载压降项（内阻 0.11 Ω，放电 −I·R、充电 +0.6·I·R，限幅 260 mV），常规模式不再只随整数百分比动。④通道优先级：实时流已给出的这一帧不再被 75 秒缓存覆盖回去；`BatteryReader.clearSysCache()` 在通道切换时清空缓存，锁定常规模式时同时 `LiveStream.unpin()`，避免常规模式里混进特权通道的读数。校验（`PowerVerify`）：`pickTrusted` 改为在四路里找「任意两两都吻合」的最大组（位掩码穷举 + `mutuallyAgree`）再取平均，一路假高不会把整组带偏；新增功率下限闸门（充电 8 mW、亮屏 15 mW、息屏 5 mW，低于即判坏帧）与 `unitClash`（两路直读差 100 倍以上标「单位可能没对上」）、`groupSize` / `rejected` 字段。导出（新增 `data/DataExport.java`）：除 HTML 外新增 CSV（UTF-8 BOM，一行一条采样，14 列）与 JSON（带 units / summary / days / apps / components / charges / samples）；HTML 报告加「数据质量」一节（覆盖度、估算占比、连续重复读数、采样断档、量级异常）与最近 120 条的内联 SVG 功率走势；数据库升 v6，采样表补 `plug` / `est` 两列，导出时能如实区分电源类型与实测 / 估算。设置页导出入口与导出页改成三格式卡片，健康数据的 Shizuku 通道也放开 sysfs 深读（B 路不再是「节点未取到」） |
| v1.2.5 | 2026-12-06 | 多核验证加严（`PowerVerify`）：`Result` 新增 `agree` / `single` / `trustedMw`，`verify()` 统计「偏差 ≤15% 的通道对」数量，任两路吻合才判通过、没有任何一对吻合时把最坏偏差从 15% 抬到 20% 防止「百分比好看但没交叉验证」；只有一路有数时置 `single`，UI 明确写「单源 1/4 · 未交叉验证」并转橙。新增两处真实性闸门：电荷计数器按格跳变的机型（MTK / OPPO 系常见 1 mAh、5 mAh、10 mAh 格），`integ()` 用相邻样本差的中位数估出格值，窗口内变化不足 3 格就不给数，避免 24 秒短窗把一格台阶算成好几瓦；单路读数超过 25 W（充电 130 W）直接判为量化跳变/单位错位，该路留空。A 路不再回退到 sysfs 计数器，否则 A / C / D 是同一曲线的三个分身，会假装「三路吻合」。常规模式准确性：`BatteryReader` 新增 `voltCalMv` 实测锚点自校准（EMA 0.9/0.1，限幅 ±120 mV，单次差 >200 mV 不学）+ 温度补偿（`(℃-25)×1.2`，限幅 ±30 mV，最终 clamp 3200–4400 mV），`curveMv()` 抽出原始曲线；电流反推门槛 700→800 µAh、窗口 8→10 s，结果走 EMA（新 45% / 旧 55%，比值超出 0.5–2 直接切换），计数器回跳 >500000 µAh 时清空平滑值。应用识别：新增 `data/Aid.java`（约 65 个 AID 名称 + `isSystemUid` / `shortOf`），`IconLoader.resolve` 在拿不到应用名时按 AID 兜底，`BaseUsage` 的 `UID_SYSTEM` 改为 `Aid.SYSTEM_IDLE`，单列门槛 60→15 秒、上限 40→60 行、加 8 秒结果缓存。安全性：`Shell.runAsRootOrShizuku` / `dump` / `batteryStatsCsv` 统一过 `readOnly()` 白名单闸门，只放行 `2>/dev/null` 这一种重定向，按词拦截 `rm/mv/cp/dd/chmod/chown/mount/setprop/insmod/mkfs/tee/install/pm/am/settings/su/sh/bash` 等，管道只允许接 `head/tail/grep/wc/sort/awk/cut/tr`，命令体必须落在 `/sys/`、`/proc/`、`id`、`dumpsys` 上；`blockedCount()` 记录被拦次数（正常应恒为 0）。流畅性：`FrameworkSampler` 的电池广播 1 秒缓存一次，5Hz 采样不再每帧都查系统。概览数值改为单行 + 自动缩字，窄屏上「≈999 mW」不再被卡片裁掉；缺数据的通道按「需 Root / 节点未取到 / 无读数 / 计数器跳变」分别说明 |
| **v1.2.4** | 2026-12-06 | 常规模式也能出应用排行：新增 `BaseUsage`，用 `UsageStatsManager` 的包级前台时长，把电荷计数器实测的总损耗按比例分摊（App 池 88%，其余归「系统与待机」），分摊总和恒等于总损耗；有 Root / Shizuku 时仍优先 `batterystats` 的 UID 级真值。设置新增「锁定常规模式」，锁定后连 `su` 探测都不做，方便在装了 Root 的机器上验证常规链路。常规模式的排行页按亮屏时长估一个屏幕功耗份额，其余归「其他」，组件图例合计与总损耗对齐；排行口径文案随通道自动切换并标注估算 |
| **v1.2.3** | 2026-12-06 | 常规模式成为默认状态：`BatteryReader` 在 `CURRENT_NOW/AVERAGE` 为 0 时，用 `CHARGE_COUNTER` 的 15–90 秒变化率反推电流（`ΔµAh × 3600 / Δs`，门槛 700 µAh 抗量化），`EXTRA_VOLTAGE` 无效时按锂电池 OCV 曲线 + 充电抬升估算电压；推算值在概览与详情标「≈」，两者都没有时显示 `--` 而不是假 0。`Shell.note` 与所有「未激活」文案改为「常规模式」，Root / Shizuku 变成可选增强；新增「后台保活」行（`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`）。无 Root 时 `BatteryAudit` 仍用「电量仓比例 + 充电会话」两路估算并说明第三路不可用 |
| **v1.2.2** | 2026-12-06 | 全厂商适配：`Shell.probeSysDir` 先试 battery/bms/primary/maxfg/sec-battery 等常见目录，找不到就扫 `/sys/class/power_supply/*`；`readSysfs` 对电压（voltage_now/voltage_avg/voltage/vbat）、电流（current_now/current_avg/current/ibat）、温度、电荷支持别名，容量与循环从 bms 补读；Root 通道加超时重试。厂商保活提示扩到三星 / 魅族 / 红魔 / 努比亚 / 摩托罗拉 / 索尼 / 华硕 / 联想 / 中兴 / 传音 / Pixel / Nothing，未识别品牌走通用方案（苹果 iOS 不在支持范围）。按需求移除「玻璃模糊强度」设置、滑杆与偏好/备份字段，背景固定 `0.55` 强度。保留上一轮修复：二级页底部留白、导出副本退回 `cacheDir`、多核缺数原因按真实窗口说明 |
| **v1.2.1** | 2026-12-06 | 设置新增「导出数据」二级页：报告内容清单 → 导出 HTML → 上次报告在应用内三级页面预览、可清除（只删预览副本，不动下载目录）；「这些数字是怎么来的」整页重排为 30 秒版 + 四路卡 + 何时看哪一路；多核验证加校准进度条、缺数原因与「这一页怎么读」；详情页去掉重复的今日小时图，统一跳概览的今日损耗明细；玻璃模糊缓存加入强度判断（拖滑杆即时生效）并调缓半径曲线；桌面小组件 / 图标页显示当前状态，新增刷新图标标题与立即刷新小组件 |
| **v1.2** | 2026-12-06 | 桌面新增「放到桌面」三选一（桌面快捷方式 / 4×2 小部件 / 悬浮胶囊，小部件被 ROM 过滤时自动推快捷方式，图标文字随电量更新）、详情页电池信息逐项核对、新增「电池数据核对」三路容量交叉验证、健康度与系统 `health` 语义分开、新增白话说明页「这些数字是怎么来的」、多核验证加采集进度与窗口门槛、今日损耗加逐小时对账、设置页统计口径改大白话 |
| **v1.1.3** | 2026-12-06 | 所有弹窗改成盖在主页上的二级页面（确认 / 预览 / 全部记录 / 交叉矩阵 / 单应用明细 / 单次充电）、实时波形连成一条连续曲线（通道由前台服务常驻持有 + 断档补齐）、多核验证扩到四路（新增短窗差分与 6 组两两偏差）、今日损耗加较昨日对比与逐时明细、排行加榜首占比与单应用 30 天趋势、充电记录加 `%/h` 速度与单次明细、小组件改为 4×2 玻璃卡并补一键添加结果回调与分步引导、主题切换改圆形揭示、设置加 GitHub 入口、数据库升 v5（电源类型 / 平均电压） |
| **v1.1.2** | 2026-12-06 | 修正历史充电峰值（早期单帧电流的毛刺被记成 46 W / 67 W，超过 30 W 一律抹平）、详情页新增「查看全部 N 条充电记录」、设置新增「清空充电记录」、小组件充电时改显「本次已充」、备份文件名精确到秒 |
| v1.1.1 | 2026-12-06 | 新增充电记录（插拔自动开收、充入电量与功率温度统计）、数据备份与恢复（JSON）、桌面小组件 4×2；充电峰值改取 7 帧中位数、不足 1 分钟文案与「最高温」标签修正、部件名与预览图补齐 |
| v1.0.3 | 2026-12-06 | HTML 单文件导出、零掉帧换肤、5Hz 实时数据流与波形重做、Shizuku 远程进程优化、采样间隔联动排行、`day_stat` / `hour_stat` 增量表、Root 授权自动跳转、ETA 与功率精度 |
| v1.0.2 | 2026-12-06 | 修复 Shizuku 启动崩溃（补 `aidl` / `shared` classes.jar）、多核验证三路全部出数、电量严格跟随状态栏、4 秒常驻后台采样线程 |
| v1.0.1 | 2026-12-06 | 新增多核验证、修复 ColorOS 90%+ 显示 100%、修复排行图标不显示、排行筛选与动画重做、滚动掉帧 15.3% → 2.4% |
| v1.0.0 | 2026-12-05 | 首个公开版本 |

完整条目见 [CHANGELOG.md](CHANGELOG.md)。

## 从源码构建

不依赖 Gradle / AGP，直接用 Android SDK 命令行工具链（aapt2 → javac → d8 → zipalign → apksigner）：

```powershell
# 需要：JDK（17+）、Android SDK（platform android-36、build-tools 36.0.0）
pwsh -File .\build.ps1
# 产物：dist\电量检测系统-1.2.6.apk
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
│  ├─ AndroidManifest.xml        权限、前台服务、Shizuku Provider、开机自启、小组件 Provider
│  ├─ res/                       图标（各密度 + 自适应）、字符串、颜色、样式、小组件布局与预览图
│  └─ src/com/batteryscope/app/
│     ├─ App C Prefs Ui Fmt Version
│     ├─ core/  Shell（Root/Shizuku 双通道）ShizukuBridge LiveStream RootManager
│     ├─ data/  Snap BatteryReader Units BsParser Db Repo StatsEngine PowerVerify HtmlExport DataExport ChargeTracker Backup
│     ├─ svc/   MonitorService（前台采样）BootReceiver OverlayCapsule（桌面胶囊）WidgetProvider WidgetPush（桌面小组件）
│     └─ ui/    MainActivity Backdrop BackdropView Blur GlassCard RingGauge LiveChart
│               BarChart StackBar RankBar NavBar Chips Slide Shapes IconLoader Page
│               EmptyArt DashboardPage RankingPage DetailPage SettingsPage
└─ docs/                         使用说明、导出样例、截图、仓库横幅
```

代码规模：60 个 Java 文件、约 13,800 行，`minSdk 26` / `targetSdk 36`，包名 `com.batteryscope.app`，APK 519 KB。

## 已知限制

- 应用级耗电归因依赖系统 `batterystats`，未激活时只能统计总量与实时功耗。
- 备份只含日 / 小时汇总、排行、组件占比与充电记录，不含逐秒原始采样（两天十几万行，信息已在日汇总里）。
- 桌面小组件的「一键固定」受 ROM 限制：部分系统（实测 HyperOS 3）会返回成功但不弹确认、部件列表里也查不到本应用（实测该入口打开的是小米应用商店的部件推荐画廊，第三方 provider 没有入口），属于桌面侧过滤，代码无法绕过。1.2 起改为三层兜底：先试一键固定，4.2 秒内没落地就改推**桌面快捷方式**（`requestPinShortcut`，图标标题随电量更新），仍不可用再打开「放到桌面」页给三种放法与分步引导。
- 电池「系统状态：良好」与「容量健康度 83%」可以同时成立：前者是内核的安全等级（电压 / 温度 / 充电行为是否安全），后者是「还能装多少电」。应用把两者分开显示，并在「电池数据核对」里用三路估算交叉验证容量，避免被误读成算错。
- 数据从安装 / 激活后开始累积，历史窗口需要时间填充；1 秒采样下原始明细只保留 48 小时（日 / 小时汇总不受影响）。
- 部分机型（如 OPPO PELM00）框架回报的 `voltage` 为无效值，未激活时电压显示 `--`，激活后由 sysfs 提供准确值。
- 部分机型 sysfs 无 `cycle_count` 节点，详情页会显示「无该节点」。
- 充电峰值会被过滤：单次峰值既要超过 30 W、又高于该次平均功率 3 倍以上，才判定为电流毛刺并按「没测到」显示；稳定快充的峰值贴近均值，不受影响。
- Shizuku 通道可以读 `sysfs` 与 `batterystats`，但写入类操作与部分受 SELinux 限制的节点仍只有 Root 能拿到。

## 路线图

- [ ] 排行支持按应用查看单日分时曲线
- [ ] 无激活场景下基于 `batterystats` 反推电压 / 电流估算
- [ ] 充电记录支持按充电器 / 线材分组对比
- [ ] 按应用冻结 / 限制耗电的快捷入口
- [ ] 更多厂商机型适配测试（欢迎提 issue 附 `dumpsys battery` 输出）

## 常见问题

<details>
<summary><b>充电记录什么时候记一条？</b></summary>

插上电源那一刻开一条，拔掉收尾；中途服务被杀或手机重启会接着补完同一条，不会拆成两段。单次超过 10 小时按截断处理，避免长时间插电把一条记录拖成几十小时。
</details>

<details>
<summary><b>恢复备份会覆盖什么？</b></summary>

只覆盖日 / 小时汇总、应用排行、组件占比与充电记录这几张汇总表，且是先清空再整份导入；逐秒原始采样不动。确认框里写明了影响范围，动手前建议先「备份数据」留一份。
</details>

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
<summary><b>四路功率为什么读数不一致？</b></summary>

A 是框架服务、B 是 sysfs 节点、C 是电荷计数器的长窗积分、D 是同一个计数器的短窗差分，采样口径与延迟都不同。界面会标注每路来源（直读 / 积分 / 分窗）与窗口、抖动、以及 6 组两两偏差；插上涓流充电时瞬时值高于净值属正常，瞬时组与净值组分开看，综合值取各自可信源的平均。
</details>

<details>
<summary><b>导出的 HTML 在哪里？</b></summary>

设置 →「数据」→「导出数据」→ 导出 HTML，会写入「下载/电量检测导出/电量检测-日期-时分.html」，单个文件、离线可读；同一页还能在应用内直接回看上一条报告。可先看 [导出样例](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html)。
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
