<div align="center">
  <img src="docs/assets/banner.jpg" alt="BatteryScope" width="100%" />
</div>

<div align="center">

<h3>BatteryScope · 电量检测系统</h3>

<p>A pure-Java Android battery &amp; power monitor. Two independent measurement paths compute power side by side; when they agree the reading is adopted, when they don't, the screen says why.</p>

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![Java](https://img.shields.io/badge/Java-native%C2%B7zero%20deps-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![Updates](https://img.shields.io/badge/updates-in--app%20from%20Releases-0A7BBB?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**Download latest**](../../releases/latest) &nbsp;·&nbsp; [User guide (中文)](docs/使用说明.md) &nbsp;·&nbsp; [Sample report](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html) &nbsp;·&nbsp; [Changelog](CHANGELOG.md) &nbsp;·&nbsp; [中文](README.md)

</div>

---

## Why this exists

The power-usage screen in Settings gives you estimates, percentages and coarse buckets — and it simply stops changing while the phone is charging. BatteryScope does something else: it samples real current and voltage continuously, computes power, and then checks that number against a completely independent data source.

The two paths fail under different conditions: one is afraid of bad frames and unit mix-ups, the other of short windows and quantised counter steps. Only when both say the same thing is the reading verified. When they disagree, the UI says whether this is a single source, a mild skew, or a real divergence — instead of printing a fake number with three decimal places.

No Root, no Shizuku required: normal permissions are enough for the full loop. Root and Shizuku are optional upgrades.

## Screens

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/01-%E6%A6%82%E8%A7%88-%E6%B5%85%E8%89%B2.png" width="260" /><br /><sub><b>Overview · light</b><br />ring gauge + live power / voltage / temp</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/03-%E8%80%97%E7%94%B5%E6%8E%92%E8%A1%8C.png" width="260" /><br /><sub><b>Drain ranking</b><br />windows / period delta / top-three podium</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/04-%E7%94%B5%E6%B1%A0%E8%AF%A6%E6%83%85.png" width="260" /><br /><sub><b>Battery detail</b><br />continuous chart · reading source · battery file</sub></td>
  </tr>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/05-%E8%AE%BE%E7%BD%AE.png" width="260" /><br /><sub><b>Settings</b><br />engine state · channels · sampling &amp; export</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/09-%E4%BB%8A%E6%97%A5%E6%8D%9F%E8%80%97%E6%98%8E%E7%BB%86.png" width="260" /><br /><sub><b>Today's drain</b><br />hourly / comparison / component mix</sub></td>
    <td align="center" width="33%"><img src="docs/screenshots/10-%E5%A4%9A%E6%A0%B8%E9%AA%8C%E8%AF%81.png" width="260" /><br /><sub><b>Four-way check</b><br />four channels + pairwise deltas</sub></td>
  </tr>
</table>

> Screenshots are from a real device (Xiaomi 24069RA21C, HyperOS 3 / Android 16). The phone was plugged in during capture, so drain and ranking read 0 / empty — they fill in once the charger is removed. Layouts of newer pages will differ from these captures.

## What it does

| Area | Detail |
| --- | --- |
| **Dual engine** | A self-built path (instantaneous current × terminal voltage at 5 Hz) and a third-party path (robust regression over charge-counter net flow) run together; agreement is judged at 15% / 40%, and every adopted value carries its source and an "estimated" flag |
| **Four-way cross-check** | Framework service, sysfs node, charge-counter long-window integration and short-window delta of the same counter; pairwise deltas, window length, jitter and a consistency score. Under 24 s it only reports "calibrating" |
| **Unit resolution** | The same raw value is read as both µA and mA and each power is checked against a physically plausible band (screen-on 0.15–22 W, screen-off 0.004–8 W, charging 0.3–130 W), so an 8 mA idle drain never shows up as 8 A |
| **Overview** | Ring gauge, charge state, power / voltage / temperature, time-to-empty, with the source labelled per number; a "last minute" card below gives the average / peak / trough power of the past 60 s and the number of valid readings, with bad frames skipped |
| **Today's drain** | mAh, percent equivalent, %/h, 24-hour hourly bars, screen / CPU / standby split, remaining-runtime estimate derived from today's own discharge rate, fully reconcilable per hour |
| **Drain ranking** | 1 / 7 / 15 / 30-day windows, highest and lowest views, all / apps / system filters; totals card with daily average and period delta, a top-three podium, the rest from #4, drill-down per app |
| **Battery detail** | Three stacked independent chart cards (power 108dp / current 96dp / voltage 84dp, each with its own scale and readout, no longer one chart switching between tiers): each has a readout strip (name + mean + large current value), a light two-line oscilloscope grid with baseline, three-layer glow stroke; a "peak 3.2 W" pill only when the crest really stands out; a plain −2m / −1m / now time axis; press-and-drag rewind up to 90 s with a bubble showing how far back and the value at the cursor, back to live 3 s after release; points are a 5-sample moving average so single-frame spikes do not stack up, while the headline number still uses the last raw frame |
| **Capacity audit** | Health from three independent estimates (kernel-learned full charge, coulomb count, charging sessions), kept separate from the kernel's "system status" safety grade |
| **Battery check-up** | Four weighted factors — capacity 40 / cycles 20 / charging temperature 20 / deep discharge 20 — and only factors that actually have data get weight; a missing factor is dropped, never filled with a default. Each factor shows the raw value and grade, with a 7-day drain chart, 30-day charging detail and 1–2 concrete suggestions from the weakest factor. Deep discharge is judged by each day's lowest recorded level, the page can re-run the check on demand, and the result is also written into the exported HTML |
| **Charging sessions** | Open on plug-in, close on unplug: energy in, duration, average / peak power, temperature range, %/h rate; 30-day summary and a full list |
| **Export** | A single self-contained HTML report (overview, hourly, 30-day bars, component mix, searchable ranking, sessions, sample log, data quality, power trend), plus CSV and JSON; the last report can be reopened in-app |
| **Backup** | One JSON with daily / hourly aggregates, ranking, component mix and sessions; restore clears those tables inside a transaction, raw samples untouched |
| **Battery alerts** | On battery, one notification at 20% (15 / 25 configurable) with "about X left at the current draw", then only every further 5%; stops once you plug in. A "you can unplug now" alert at 90%, re-armed below 88%. Own notification channel, mute it independently |
| **Home screen** | Pinned shortcut (title follows battery level), 4×2 glass widget, floating capsule — with automatic fallback when a ROM filters the widget entry |
| **Interface** | Liquid-glass cards and floating capsule navigation; the settings home is just three collapsible groups (engine / channel / sampling & appearance) plus three entry rows (alerts / data & export / about & updates), each title row carrying a live status summary and opening a bottom sheet; sixteen hand-drawn vector glyphs instead of CJK characters as icons, which some font fallbacks squeeze or misalign; one light colour scheme, no theme switching |

## How the dual engine works

```text
SelfProvider        battery broadcast / 5 Hz resident sampler → current × terminal voltage → instantaneous power
ThirdPartyProvider  charge counter → median slope over 45 s–8 min sample pairs → net power
                    ↓
               Fusion decision
                    ↓
        Meter (source · method · estimated flag · self-confidence)
```

- **Why two**: the self-built path is vulnerable to bad frames and unit mix-ups; the counter path is vulnerable to short windows and quantised steps. Their failure modes barely overlap. With one number, a mistake goes unnoticed; with two, a suspicious curve can be caught on the spot.
- **The third-party path reads nothing extra**: only system raw data (charge counter + broadcast voltage), deliberately not reusing the self-built unit logic or filtering. The background sampler feeds it a frame every 4 s, so its 45–90 s window fills on its own; when the window is full and the counter genuinely does not move it reports "0 mW · net flow 0" (what a full, idle battery looks like) instead of staying blank — but it never falls back to the instantaneous framework current, which would make both paths read the same number and pretend to be a cross-check, the worst kind of fake verification.
- **Fusion rules are fixed**: ≤15% power difference → "both agree", average the two; 15–40% → "mild skew", take the higher-confidence one; above 40% → "divergent", still show a value but list the usual causes (ROM current units, charger-side vs battery-side measurement, counter steps). A single valid path is labelled as a single source.
- **Switchable**: the dual engine can be turned off, and the primary display engine set to auto / self-first / third-party-first in Settings.

```mermaid
flowchart LR
  B["Battery broadcast<br/>BatteryManager"] --> S["SelfProvider<br/>current × terminal voltage"]
  X["Root / Shizuku / sysfs<br/>5 Hz resident sampler"] --> S
  B --> T["ThirdPartyProvider<br/>Theil–Sen slope over charge counter"]
  S --> F["Fusion<br/>agree → mean · mild skew → higher confidence · divergent → explain"]
  T --> F
  F --> M["Meter<br/>value + source + estimated flag"]
  M --> UI["Overview · Detail · Settings"]
  M --> DB[("SQLite<br/>samples · day / hour aggregates")]
  DB --> R["Ranking · drain · health"]
  DB --> E["Export HTML · CSV · JSON"]
  DB --> C["Charging sessions"]
  DB --> W["Widget · overlay capsule"]
```

## Where the numbers come from

- **Battery level**: from the system status-bar broadcast `level / scale`; some ROMs pin `BATTERY_PROPERTY_CAPACITY` at 100, so it is only a fallback.
- **Drain**: charge-counter deltas (µAh → mAh) where available, otherwise current integration. Discharge is not accumulated while charging, so drain and ranking pause on the charger.
- **Power**: `P = U × I` averaged over the last 3 s; units are decided by the plausible-band test, not a single threshold guess.
- **Attribution**: with Root / Shizuku, `batterystats` per-UID deltas; in regular mode, measured total drain is apportioned by foreground time from Usage Access, always summing back to the total, with a separate "system &amp; idle" row.
- **Health**: three independent estimates — kernel full-charge ÷ design capacity, coulomb count ÷ current percent, and charging sessions (energy in ÷ percent gained). Pairwise deltas ≤15% count as agreement, with a high / medium / low confidence label. The kernel `health` field is a safety grade, not remaining capacity, so the UI keeps them apart.
- **Guards**: whole-device power while charging cannot be tens of milliwatts, so anything under 50 mW is hidden; a channel reading above 25 W (130 W while charging) is treated as a quantisation jump or unit mix-up and left blank.

## Design and implementation

- **Liquid glass**: each card samples a 1/8-resolution blurred copy of the backdrop as a `BitmapShader` with `CLAMP`, so glass never shifts or turns into grey blocks while scrolling; the backdrop is rebuilt only when the size changes.
- **One colour scheme**: light theme fixed, the theme-swap pipeline and reveal animation are gone and take no part in any screen flow, so there are fewer moving parts to crash.
- **Floating navigation with press-and-slide**: rounded capsule nav with a highlighted selection; segmented controls and the nav support press-drag, the highlight tracking the finger and snapping on release, tap still works.
- **Continuous live stream**: a resident process (Root `su -c` loop / Shizuku remote process) reads `current_now / voltage_now` at 5 Hz into a 3-minute ring buffer; gaps after 2.4 s are filled from framework readings and a 7 s silence forces a reconnect, so the chart is one continuous curve instead of segments.
- **Absolute-time aligned sampling**: 1 s / 5 s / 10 s / 1 min intervals aligned to whole-second boundaries, measured jitter ≤2 ms.
- **The notification tells the truth**: the title says charging / discharging / fully charged, and the expanded view carries voltage, current, data source (estimated or measured) and the current sampling interval; at 5 Hz identical strings are not re-set, and the state capsule is only rebuilt when the state really changes.
- **Read-only command gate**: every Root / Shizuku command passes a whitelist — only `2>/dev/null` redirection allowed, write commands blocked by word, pipes limited to `head / tail / grep / wc / sort / awk / cut / tr`, and the command body must target `/sys/`, `/proc/`, `id` or `dumpsys`. Blocked attempts are counted and queryable.
- **Zero-dependency footprint**: no AndroidX, no Material — every view is hand-drawn on framework classes, keeping the APK a few hundred KB.

## Quick start

**Requirements**: Android 8.0+ (API 26); tested across MIUI / HyperOS, ColorOS / realme UI, OriginOS, HarmonyOS (Android-compatible) and AOSP.

**1. Install**

Download the APK from [Releases](../../releases/latest) and install it from a file manager (ColorOS / OriginOS need "install unknown apps" allowed). ColorOS blocks a plain `adb install` (`OPLUS_ADB_INSTALL_CANCEL`); the Root route works:

```bash
adb push BatteryScope.apk /data/local/tmp/bs.apk
adb shell "su -c 'pm install -r -d --user 0 /data/local/tmp/bs.apk'"
```

**2. Three capability tiers**

| Channel | How to enable | What you get |
| --- | --- | --- |
| **Regular mode** (default) | just install | live power / voltage / temperature, total drain, charging sessions, export; current is derived from the charge counter when the framework reports none, voltage is estimated from the level curve and marked "≈" |
| **Shizuku** (no Root) | install Shizuku, start its service, grant in-app | everything above plus sysfs detail and per-app `batterystats` attribution, read-only over a remote process |
| **Root** | allow `su` in Magisk / KernelSU / APatch | everything above with the widest node access; if Root exists but the app is not allowed, "detect and activate" jumps to the manager's superuser page |

**3. Optional permissions**

Usage Access lets drain be attributed to the app in the foreground; for reliable background sampling allow autostart and background running (ColorOS: Battery → App battery management). Step-by-step activation and per-ROM notes live in [docs/使用说明.md](docs/使用说明.md) (Chinese).

**4. In-app updates**

No more hopping into a browser to find the repo. On launch the app quietly compares itself with the latest stable GitHub release (at most once every 6 hours, switchable under Settings → About &amp; updates). When a newer version exists it opens a "new version vX" sheet with current → latest, package name, APK size and the release notes; tapping **Update now** downloads the APK in-app with a live percentage and then hands it to the system installer.

Every download is checked three ways before it reaches the installer: byte count must equal the release asset size, the APK's package name must be `com.batteryscope.app`, and its `versionName` must match the release tag. Anything off and the file is deleted with the reason shown. First update needs "install unknown apps" for this app; the sheet gives you the shortcut to grant it. If you downloaded the APK but closed the system installer, the next visit offers **Install now** and re-checks package name, version and size instead of downloading again.

## Build from source

No Gradle / AGP — the SDK command-line toolchain directly (aapt2 → javac → d8 → zipalign → apksigner):

```powershell
# Requires JDK 17+ and Android SDK (platform android-36, build-tools 36.0.0)
pwsh -File .\build.ps1
# Output: dist\电量检测系统-<version>.apk
```

> The build script contains Chinese text, so run it with PowerShell 7 (`pwsh`); Windows PowerShell 5.1 reads it as ANSI and fails to parse.

Bring your own signing key (the repository ships no signing material):

```bash
keytool -genkeypair -keystore tools/batteryscope.keystore -alias batteryscope \
  -keyalg RSA -keysize 2048 -validity 36500 \
  -storepass batteryscope -keypass batteryscope -dname "CN=BatteryScope"
```

- `aapt2` cannot handle non-ASCII directory names, so `build.ps1` copies `app\` and `libs\` into `%TEMP%\bsbuild` (ASCII path), builds there and copies the APK back to `dist\`.
- Shizuku (`dev.rikka.shizuku:api` / `provider` / `aidl` / `shared`) is pre-extracted into `libs\*-classes.jar`.

## Repository layout

```
电量检测系统/
├─ build.ps1                     hand-rolled build (aapt2 → javac → d8 → zipalign → apksigner)
├─ dist/                         local build output (gitignored; releases are the official channel)
├─ libs/                         Shizuku api / provider / aidl / shared classes.jar
├─ tools/                        local signing material (gitignored)
├─ app/
│  ├─ AndroidManifest.xml        permissions, foreground service, Shizuku provider, boot, widget
│  ├─ res/                       icons, strings, colors, styles, widget layout and preview
│  └─ src/com/batteryscope/app/
│     ├─ App  C  Prefs  Ui  Fmt  Version
│     ├─ core/    Shell (Root / Shizuku dual channel + read-only gate)  ShizukuBridge
│     │           LiveStream (5 Hz resident sampler)  RootManager
│     ├─ engine/  Meter (unified reading)  Provider (engine interface)
│     │           SelfProvider (instantaneous)  ThirdPartyProvider (charge integration)
│     │           Fusion (dual-source decision)  EngineHub (scheduling + cache + preference)
│     ├─ data/    BatteryReader  Units  BsParser  Snap  Db  Repo
│     │           StatsEngine  PowerVerify  BaseUsage  Aid  BatteryAudit
│     │           ChargeTracker  Backup  HtmlExport  DataExport
│     ├─ svc/     MonitorService (foreground sampling)  BootReceiver
│     │           OverlayCapsule  WidgetProvider  WidgetPush  PinShortcut
│     └─ ui/      MainActivity  Page  Backdrop  Blur  GlassCard  RingGauge  LiveChart
│                 BarChart  StackBar  RankBar  NavBar  Chips  Sheet  Slide  Shapes
│                 SettingRow  BatteryInfoCard  IconLoader  Glyph  HtmlViewer
│                 DataGuide  DashboardPage  RankingPage  DetailPage  SettingsPage  ExportPage
└─ docs/                         user guide, sample export, screenshots, banner
```

## FAQ

<details>
<summary><b>Do I need Root?</b></summary>

No. Regular mode already covers live battery level, power, temperature, total drain, charging sessions and exports; Shizuku adds a read-only layer without Root; Root only widens node access.
</details>

<details>
<summary><b>Why does today's drain show 0 mAh?</b></summary>

Discharge is not accumulated while the phone is charging, so drain and ranking pause; they resume once unplugged. The first few minutes after install are also still collecting data.
</details>

<details>
<summary><b>The two engines disagree — is that a bug?</b></summary>

Not necessarily. Within 15% they agree; 15–40% is common while charging (charger-side vs battery-side measurement) or when the counter steps; above 40% and persistent, the UI marks it "divergent", lists the usual causes, and the four-way page shows which channel is drifting.
</details>

<details>
<summary><b>Where are the exported reports?</b></summary>

Settings → "Data &amp; export" → "Export data", written to `Download/电量检测导出/` as HTML / CSV / JSON — single-file and offline-readable; the last report can also be reopened in-app. See the [sample report](docs/%E5%AF%BC%E5%87%BA%E6%A0%B7%E4%BE%8B-1.0.3.html).
</details>

<details>
<summary><b>The widget will not pin — what now?</b></summary>

Some ROMs (HyperOS 3 in our tests) only surface the app-store widget gallery to third-party providers and return a false success. The app falls back to a pinned shortcut whose title follows the battery level, and the "put on home screen" page walks through all three placements manually.
</details>

## Known limitations

- Per-app attribution relies on `batterystats`; without activation you get totals and live power, or an estimate apportioned by foreground time.
- Backups skip per-second raw samples (tens of thousands of rows per two days; the information lives in the daily / hourly aggregates).
- On some devices the framework `voltage` is invalid and shows "--" until activated; some kernels expose no `cycle_count`, and the detail page says so.
- Raw samples are kept for 48 hours at 1-second sampling; daily and hourly aggregates are unaffected.
- Shizuku can read `sysfs` and `batterystats`, but write operations and some SELinux-restricted nodes still require Root.

## Privacy

The app opens exactly one kind of network connection: asking this repository's GitHub Releases for the latest stable version, and — after you tap "Update now" — downloading that APK. Readings, app lists and history are never uploaded; everything stays in a local SQLite file and can be exported or cleared at any time. No other request is ever made. See [PRIVACY.md](PRIVACY.md).

## License

[MIT](LICENSE). The bundled Shizuku libraries (`dev.rikka.shizuku`) follow their upstream licenses and are used only as compiled artifacts during the build.

<div align="center"><sub>If this project helps you, a ⭐ Star is appreciated</sub></div>
