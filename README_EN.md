<div align="center">
  <img src="docs/assets/banner.jpg" alt="BatteryScope" width="100%" />
</div>

<div align="center">

<h3>BatteryScope — 电量检测系统</h3>

<p>A pure-Java Android battery & power monitor with a fully Chinese UI, liquid-glass design,<br />and two activation channels: <b>Root</b> and <b>Shizuku</b>.</p>

![Version](https://img.shields.io/badge/version-1.2.6-2EA043?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![targetSdk](https://img.shields.io/badge/targetSdk-36-4285F4?style=flat-square)
![Java](https://img.shields.io/badge/Java-13.8k%20lines-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![Size](https://img.shields.io/badge/APK-519%20KB-7C3AED?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**Download APK**](../../releases/latest) &nbsp;·&nbsp; [中文说明](README.md) &nbsp;·&nbsp; [Issues](../../issues)

</div>

---

### Features

- **Dashboard** — ring gauge for battery level, charge state, live power (W), voltage (V), temperature (℃), estimated remaining time, and which data source is active.
- **Daily drain** — mAh consumed today, converted battery percentage, drain rate (%/h), 24-hour bar chart, split by screen / CPU / standby.
- **App ranking** — 1 / 7 / 15 / 30-day windows, "most drained" and "least drained" views, All / Apps / System filters, champion card plus a full list with share bars.
- **Battery detail** — a 5 Hz live waveform of power / current / voltage scrolling in real time, peaks and averages, full-charge capacity, design capacity, health and cycle count.
- **Charge sessions** — a record opens when the charger is plugged in and closes when unplugged: mAh charged (charge-counter delta, falling back to current integration), duration, time-weighted average power, peak power (median of the last 7 frames, so one-frame current spikes don't fake a 60 W peak) and temperature extremes. A session interrupted by a service restart continues on the same row instead of splitting in two.
- **Backup & restore** — daily / hourly summaries, app ranking, component split, charge sessions and preferences are exported as one JSON (`schema=2`, now including plug type and average voltage per session) into `Download/电量检测导出/`; restoring verifies the header, then clears those tables in a transaction and imports the file wholesale. Raw per-second samples are never touched, and `schema=1` files still import.
- **Home widget** — a 4×2 glass card: ring gauge, state pill, power and temperature, matching the app's palette; tapping opens the app. The ring is drawn on a canvas (270° arc, colour by level), light/dark backgrounds follow the theme, and the foreground service refreshes it every 30 s instead of waiting for the system's 30-minute tick. "Pin to home" reports a result callback; when the launcher drops the request (HyperOS filters third-party widgets), a step-by-step guide opens after 4.2 s instead of a dead tap.
- **Multi-source verification** — four independent power estimates cross-checked: A (framework `CURRENT_NOW`, 30 s mean, degrades to framework charge-counter integration when the ROM reports a bogus current), B (sysfs `current_now × voltage_now`, 12-frame mean), C (charge-counter least-squares regression over 360–600 s), D (short-window difference of the same counter over 60–90 s). Each row shows its window and jitter, with six pairwise deltas and a weighted consistency score (instantaneous A/B and net C/D are averaged separately). Idle at full charge reports `IDLE 0 mW` instead of "no data". Enabled by default; the card opens a full cross-check matrix.
- **Second-level pages** — dialogs are gone: confirmations, widget preview, all charge records, the cross-check matrix, per-app detail and per-session detail are full-screen pages layered over the dashboard, sharing the same light blobs, glass cards and a back button; they slide in from the right while cards rise one after another.
- **HTML export** — one tap produces a single self-contained report (metrics, today's hourly bars, 30-day bars, component split, searchable app ranking, charge-session table, collapsible raw samples) written to `Download/电量检测导出/`, readable offline, with a light/dark theme toggle in the corner. Since 1.2.1 the export flow lives on its own page: it lists what the report contains, exports, and keeps an in-app copy of the last report that can be reopened in a third-level WebView page or cleared without touching the exported file.

### Design highlights

- Glass cards sample a 1/8-resolution blurred copy of the live backdrop as a `BitmapShader` with `CLAMP` addressing, so the blur stays aligned while scrolling.
- Floating glass bottom navigation plus chip selectors that switch by **press-and-slide**: the highlight follows your finger and snaps to the nearest item, tapping still works.
- Jank-free theme switching: the change is pipelined across frames (snapshot → recolor → rebuild), and the rebuilt frame is revealed by a circle expanding from the tap point (inverse circular clip, 460 ms, with a fading accent ring). Scroll position preserved.
- Absolute-time aligned sampling with ≤ 2 ms jitter; `batterystats` attribution is paced by the sampling interval itself (1 s interval ≈ one attribution every 5 s, since a dump costs 200–400 ms of system CPU).
- A single long-lived privileged process (Root `su -c` loop or a Shizuku remote process) streams `current_now / voltage_now` at 5 Hz into a 3-minute ring buffer shared by the waveform, power readout, ETA and verification panel.
- Battery level follows the system status-bar `level / scale`; vendor `BATTERY_PROPERTY_CAPACITY` is only a fallback, fixing ColorOS devices that report 100% while the UI shows 90-something.
- No AndroidX or Material dependency; all views are hand-drawn on the framework. APK is **519 KB** (60 Java files, ~13,800 lines).

### Download

| Version | Date | APK | Size | Highlights |
| --- | --- | --- | --- | --- |
| **v1.2.6** (latest) | 2026-12-07 | [BatteryScope-1.2.6.apk](../../releases/download/v1.2.6/BatteryScope-1.2.6.apk) | 515 KB | Fixes power / current / voltage that either froze or sat far too high or too low on all three channels. The old "anything under 20000 must be mA" rule turned an idle 8 mA reading into 8 A (~30 W) and left a -150 mA discharge unconverted; a new `Units` helper computes power both ways and keeps whichever lands inside a physically sane band (screen on 0.15–22 W, screen off 4–8000 mW, charging 0.3–130 W), remembers the verdict per channel for 5 minutes and keeps hard bounds as a backstop. Current cache now expires after 15 s, charge-counter regression scans 20 s–10 min instead of 96 s (a 5 mAh-per-step phone needs 120 s to move one step), and regular-mode voltage gains an I·R load-drop term (0.11 Ω, capped at 260 mV) so it no longer sticks. Verification picks the largest mutually-agreeing group of the four channels via bitmask search, adds power floor gates (8 / 15 / 5 mW) and a 100× unit-clash flag. Export gains CSV (UTF-8 BOM, 14 columns) and JSON (units, summary, days, apps, components, charges, samples) alongside the HTML report, which now carries a "data quality" section (coverage, estimate share, repeated readings, gaps, magnitude anomalies) and an inline SVG power sparkline. DB v6 stores plug type and estimate flags per sample, and Shizuku also deep-reads sysfs so channel B is no longer empty |
| v1.2.5 | 2026-12-06 | [BatteryScope-1.2.5.apk](../../releases/download/v1.2.5/BatteryScope-1.2.5.apk) | 511 KB | Multi-core verification is on by default and stricter: four independent channels must agree on at least one pair before a reading counts as verified, and a single-channel reading is labelled "single source · not cross-checked" instead of being dressed up as verification. Phones whose charge counter moves in coarse steps no longer report phantom multi-watt numbers from one quantisation step. Regular mode self-calibrates estimated voltage against real readings with temperature compensation, and derived current is smoothed. A built-in AID name table replaces bare "UID 1002" rows, and Root/Shizuku commands now pass a read-only allow-list gate |
| v1.2.4 | 2026-12-06 | [BatteryScope-1.2.4.apk](../../releases/download/v1.2.4/BatteryScope-1.2.4.apk) | 507 KB | Regular mode now has app-level ranking: with Usage Access granted, measured drain is split across apps by foreground time and always sums back to the measured total; a "System & idle" row keeps the ledger balanced. Root/Shizuku can be layered on top and automatically switch to true UID data; a "Lock regular mode" switch lets you verify the no-root path on a rooted phone |
| v1.2.3 | 2026-12-06 | [BatteryScope-1.2.3.apk](../../releases/download/v1.2.3/BatteryScope-1.2.3.apk) | 507 KB | Regular mode: no Root, no Shizuku — normal Android permissions are enough for live power, daily drain, charge sessions and HTML export. When framework current is 0 the app derives it from `CHARGE_COUNTER` deltas; when voltage is invalid it estimates from the Li-ion OCV curve and marks values with "≈". Normal mode is the default state, Root/Shizuku become optional upgrades, and a one-tap battery-optimisation exemption was added |
| v1.2.2 | 2026-12-06 | [BatteryScope-1.2.2.apk](../../releases/download/v1.2.2/BatteryScope-1.2.2.apk) | 503 KB | Full-vendor battery nodes: curated directories first, then a scan of `/sys/class/power_supply/*`; voltage/current/temp aliases, capacity and cycle count fall back to `bms`, Root calls retry on timeout. Vendor keep-alive guidance now covers Samsung, Meizu, RedMagic/Nubia, Motorola, Sony, ASUS, Lenovo, ZTE, Transsion, Pixel and Nothing, with a generic path for unknown brands (iOS unsupported). The blur-strength setting, slider, pref and backup field were removed on request; the glass backdrop uses a fixed strength |
| v1.2.1 | 2026-12-06 | [BatteryScope-1.2.1.apk](../../releases/download/v1.2.1/BatteryScope-1.2.1.apk) | 503 KB | Settings gains an "Export data" page (report contents → export HTML → reopen the last report in an in-app WebView, or clear it), the "where do these numbers come from" page rewritten around a 30-second version, multi-core check gets a calibration bar and reading guide, detail page drops the duplicate hourly chart, blur slider now actually applies, widget/icon page shows pinned state plus manual refresh buttons |
| v1.2 | 2026-12-06 | [BatteryScope-1.2.apk](../../releases/download/v1.2/BatteryScope-1.2.apk) | 495 KB | Home-screen placement finally works (shortcut / widget / capsule), three-way battery capacity audit, health vs. system status explained separately, plain-language "where do these numbers come from" page, calibration progress in multi-core check, per-hour reconciliation, plain-language metrics wording |
| v1.1.3 | 2026-12-06 | [BatteryScope-1.1.3.apk](../../releases/download/v1.1.3/BatteryScope-1.1.3.apk) | 487 KB | dialogs replaced by second-level pages, continuous live waveform, four-way power verification, GitHub entry, reworked widget with add-guide, circular theme reveal, charge/data upgrade |
| v1.1.2 | 2026-12-06 | [BatteryScope-1.1.2.apk](../../releases/download/v1.1.2/BatteryScope-1.1.2.apk) | 458 KB | historical charge peaks corrected, "view all charge records", clear charge history, charging-aware widget footer, second-precision backup names |
| v1.0.3 | 2026-12-06 | [BatteryScope-1.0.3.apk](../../releases/download/v1.0.3/BatteryScope-1.0.3.apk) | 414 KB | single-file HTML report, 5 Hz waveform, zero-jank theme pipeline, Shizuku remote process |
| v1.0.0 | 2026-12-05 | [BatteryScope-1.0.0.apk](../../releases/download/v1.0.0/BatteryScope-1.0.0.apk) | 374 KB | first public release |

> Each release appends one row; existing rows are never rewritten or merged. v1.1.1 was an internal iteration and has no standalone package.

### Quick start

1. Download the APK from [Releases](../../releases/latest) and install it (allow "install unknown apps" on ColorOS / OriginOS).
2. Optionally activate Root (allow `su` in Magisk / KernelSU / APatch) or Shizuku (install the service, then tap "授权").
3. Grant "Usage access" so drain can be attributed to foreground apps.

Without activation the app still shows live battery level, power, voltage, temperature and total drain; activation unlocks sysfs detail, health and per-app attribution.

### Build from source

No Gradle/AGP — plain SDK command line tools (aapt2 → javac → d8 → zipalign → apksigner):

```powershell
# Requires JDK 17+ and Android SDK (platform android-36, build-tools 36.0.0)
pwsh -File .\build.ps1
```

The script contains Chinese text: run it with PowerShell 7 (`pwsh`), not Windows PowerShell 5.1. Bring your own signing key; no signing material is included in this repository.

### Privacy

The app declares **no INTERNET permission**. Nothing leaves the device: all readings and history live in a local SQLite database and can be exported as a single HTML file at any time. See [PRIVACY.md](PRIVACY.md).

### Changelog

See [CHANGELOG.md](CHANGELOG.md) — v1.2 adds a real home-screen path (dynamic shortcut pinned via requestPinShortcut, 4×2 widget, floating capsule), three-way capacity cross-check, a plain-language explainer page, calibration states in multi-core verification, and plain-language metric wording. v1.1.3 turned every dialog into a full-screen second-level page, keeps the live waveform continuous (the privileged channel is pinned by the foreground service with gap filling), expands verification to four sources with six pairwise deltas, adds a day-over-day comparison and hourly detail for today's drain, top-app share and a 30-day per-app trend, a `%/h` charge rate plus per-session detail, a 4×2 glass widget with a pin-result callback and step-by-step guide, a circular theme reveal, a GitHub entry in settings, and DB v5 (plug type / average voltage); v1.1.2 cleans bogus historical peaks (single-frame spikes had logged 46 W / 67 W USB sessions), adds a "view all charge records" list, a "clear charge history" action, a charging-aware widget footer and second-precision backup filenames; v1.1.1 added charge-session tracking, JSON backup/restore and a 4×2 home widget; v1.0.3 added HTML export, a 5 Hz live stream with a rebuilt waveform, a zero-jank theme pipeline, Shizuku remote-process reads, and incremental `day_stat` / `hour_stat` tables.

### License

[MIT](LICENSE). The bundled Shizuku `api` / `provider` / `aidl` / `shared` jars are used under their own upstream license.
