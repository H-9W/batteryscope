<div align="center">
  <img src="docs/assets/banner.jpg" alt="BatteryScope" width="100%" />
</div>

<div align="center">

<h3>BatteryScope — 电量检测系统</h3>

<p>A pure-Java Android battery & power monitor with a fully Chinese UI, liquid-glass design,<br />and two activation channels: <b>Root</b> and <b>Shizuku</b>.</p>

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)
![targetSdk](https://img.shields.io/badge/targetSdk-36-4285F4?style=flat-square)
![Java](https://img.shields.io/badge/Java-4.9k%20lines-E76F00?logo=openjdk&logoColor=white&style=flat-square)
![License](https://img.shields.io/badge/license-MIT-2EA043?style=flat-square)

[**Download APK**](../../releases/latest) &nbsp;·&nbsp; [中文说明](README.md) &nbsp;·&nbsp; [Issues](../../issues)

</div>

---

### Features

- **Dashboard** — ring gauge for battery level, live power (W), voltage (V), temperature (℃), charging state, and which data source is in use.
- **Daily drain** — mAh consumed today, converted battery percentage, drain rate (%/h), 24-hour bar chart, split by screen / CPU / standby.
- **App ranking** — 1 / 7 / 15 / 30-day windows, "most drained" and "least drained" views, champion card plus a full list with share bars.
- **Battery detail** — real-time power / current / voltage trend lines, peaks and averages, full-charge capacity, design capacity, health and cycle count.
- **Settings** — Root / Shizuku activation and status, sampling interval (1 s / 5 s / 10 s / 1 min), glass blur strength, theme, floating capsule, usage-access permission, CSV export.

### Design highlights

- Glass cards sample a 1/8-resolution blurred copy of the live backdrop as a `BitmapShader` with `CLAMP` addressing, so the blur stays aligned while scrolling.
- Floating glass bottom navigation plus chip selectors that switch by **press-and-slide**: the highlight follows your finger and snaps to the nearest item, tapping still works.
- Theme switching happens in place — no Activity restart, old frame cross-fades out, scroll position preserved.
- Absolute-time aligned sampling with ≤ 2 ms jitter.
- No AndroidX or Material dependency; all views are hand-drawn on the framework. APK is **374 KB**.

### Quick start

1. Download the APK from [Releases](../../releases/latest) and install it (allow "install unknown apps" on ColorOS / OriginOS).
2. Optionally activate Root (allow `su` in Magisk / KernelSU) or Shizuku (install the service, then tap "授权").
3. Grant "Usage access" so drain can be attributed to foreground apps.

Without activation the app still shows live battery level, power, voltage, temperature, and total drain; activation unlocks sysfs detail, health and per-app attribution.

### Build from source

No Gradle/AGP — plain SDK command line tools (aapt2 → javac → d8 → zipalign → apksigner):

```powershell
# Requires JDK 17 and Android SDK (platform android-36, build-tools 36.0.0)
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

Bring your own signing key; no signing material is included in this repository.

### Privacy

The app declares **no INTERNET permission**. Nothing leaves the device: all readings and history live in a local SQLite database and can be exported as CSV at any time. See [PRIVACY.md](PRIVACY.md).

### License

[MIT](LICENSE). The bundled Shizuku `api` / `provider` jars are used under their own upstream license.
