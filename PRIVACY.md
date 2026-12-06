# 隐私说明

电量检测系统（BatteryScope，包名 `com.batteryscope.app`）是一个**完全离线**的本机工具。

## 不联网

- `AndroidManifest.xml` 未声明 `android.permission.INTERNET`，应用在网络层面不具备出网能力。
- 没有统计 SDK、广告 SDK、崩溃上报或远程配置，代码中不存在任何 HTTP 请求。
- 设置页的「GitHub 仓库」只是发一条 `ACTION_VIEW` 把地址交给系统浏览器打开，应用本身仍然不出网。

## 数据存在哪里

- 采样记录、每日损耗、应用归因结果、充电记录全部写入应用私有目录下的 SQLite 数据库（`/data/data/com.batteryscope.app/`）。
- 除用户主动「导出 HTML」或「备份数据」外，没有任何数据离开设备；导出文件由用户自行选择保存位置。
- 「备份数据」写出的 JSON 只在汇总层面（日 / 小时汇总、应用排行、组件占比、充电记录与偏好），不含逐秒原始采样；文件落在系统「下载/电量检测导出/」，用系统文件管理器即可查看或删除。

## 申请了哪些权限，用来做什么

| 权限 | 用途 |
| --- | --- |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 常驻前台服务按设定间隔采样电量数据 |
| `POST_NOTIFICATIONS` | 前台服务通知与采样状态提示 |
| `RECEIVE_BOOT_COMPLETED` | 重启后恢复采样，保持损耗统计连续 |
| `PACKAGE_USAGE_STATS`（需用户手动授权） | 识别前台应用，把耗电归因到具体 App |
| `QUERY_ALL_PACKAGES` | 把 UID 解析成应用名称 / 图标 |
| `SYSTEM_ALERT_WINDOW` | 桌面悬浮胶囊显示电量 / 功率 / 温度 |
| `moe.shizuku.manager.permission.API_V23` | 通过 Shizuku 以 shell 权限执行只读系统命令 |

## 激活通道读什么

- Root / Shizuku 仅用于执行**只读**命令：读取 `sysfs` 电池节点与 `dumpsys batterystats` 文本。
- 不写系统分区、不修改系统设置、不上传命令输出。

## 删除数据

- 设置页可清空统计；也可只「清空充电记录」（仅删插拔生成的充电历史，采样与排行保留）；卸载应用会连同数据库一起删除。
- 「恢复数据」只读你通过系统文件选择器挑中的那一个 JSON，不扫描其它文件，也不会长期持有该文件的访问权限。
