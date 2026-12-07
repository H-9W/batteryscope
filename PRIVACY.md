# 隐私说明

电量检测系统（BatteryScope，包名 `com.batteryscope.app`）是一个**读数和记录完全留在本机**的工具，唯一的联网行为是检查并下载本应用的新版本。

## 唯一的联网行为：在线更新

- 1.3.1 起 `AndroidManifest.xml` 声明了 `android.permission.INTERNET` 与 `android.permission.ACCESS_NETWORK_STATE`，但整个应用只有一处代码会发请求：`update/Updater`。
- 请求地址只有两个：`https://api.github.com/repos/H-9W/batteryscope/releases/latest`（取最新正式版的标签、说明与资产列表），以及该 Release 里 APK 的 `browser_download_url`（下载安装包本体）。
- 请求只带三样东西：`User-Agent: BatteryScope/<版本号>`、`Accept: application/vnd.github+json`、常规 HTTP 头。不上传设备标识、不读取你的账号、不带任何电量或应用数据。
- 不会静默安装：下载完成后由系统安装器确认，用户不同意就装不上。下载的文件只放在应用私有缓存目录 `cache/update.apk`，下一次检查或下一次更新时覆盖 / 删除，安装失败或取消时也会清掉。

## 除此之外

- 没有统计 SDK、广告 SDK、崩溃上报或远程配置；代码里没有第二个域名。
- 设置页的「GitHub 仓库」只是发一条 `ACTION_VIEW` 把地址交给系统浏览器打开，应用本身不发请求。
- 除更新外的全部功能（实时读数、损耗、排行、充电记录、导出、备份）离线可用。

## 数据存在哪里

- 采样记录、每日损耗、应用归因结果、充电记录全部写入应用私有目录下的 SQLite 数据库（`/data/data/com.batteryscope.app/`）。
- 除用户主动「导出 HTML」或「备份数据」外，没有任何数据离开设备；导出文件由用户自行选择保存位置。
- 「备份数据」写出的 JSON 只在汇总层面（日 / 小时汇总、应用排行、组件占比、充电记录与偏好），不含逐秒原始采样；文件落在系统「下载/电量检测导出/」，用系统文件管理器即可查看或删除。

## 申请了哪些权限，用来做什么

| 权限 | 用途 |
| --- | --- |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 常驻前台服务按设定间隔采样电量数据 |
| `POST_NOTIFICATIONS` | 前台服务通知与采样状态提示；1.3.4 起低电量与充满提醒也走它（本地判断、本地发通知，不出设备） |
| `RECEIVE_BOOT_COMPLETED` | 重启后恢复采样，保持损耗统计连续 |
| `PACKAGE_USAGE_STATS`（需用户手动授权） | 识别前台应用，把耗电归因到具体 App |
| `QUERY_ALL_PACKAGES` | 把 UID 解析成应用名称 / 图标 |
| `SYSTEM_ALERT_WINDOW` | 桌面悬浮胶囊显示电量 / 功率 / 温度 |
| `moe.shizuku.manager.permission.API_V23` | 通过 Shizuku 以 shell 权限执行只读系统命令 |
| `INTERNET` / `ACCESS_NETWORK_STATE` | 只用于检查 GitHub 上的最新正式版、下载该版本 APK |
| `REQUEST_INSTALL_PACKAGES` | 把下载好的 APK 交给系统安装器；未授权时引导用户去开启，不绕过系统确认 |

## 激活通道读什么

- Root / Shizuku 仅用于执行**只读**命令：读取 `sysfs` 电池节点与 `dumpsys batterystats` 文本。
- 不写系统分区、不修改系统设置、不上传命令输出。

## 删除数据

- 设置页可清空统计；也可只「清空充电记录」（仅删插拔生成的充电历史，采样与排行保留）；卸载应用会连同数据库一起删除。
- 「恢复数据」只读你通过系统文件选择器挑中的那一个 JSON，不扫描其它文件，也不会长期持有该文件的访问权限。
