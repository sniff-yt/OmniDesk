# OmniDesk

Universal **Material 3 Expressive** Android desktop environment (Samsung DeX + Linux distro styles) for **Samsung, Xiaomi, Redmi, Poco, Vivo, iQOO, Oppo, OnePlus, Realme, Motorola, Pixel, Nothing, Honor, Huawei, Asus, Sony, Nokia/HMD, Infinix, Tecno, and other Android phones** — paired with a real-time **Test Lab** powered by Android `VirtualDisplay` and your bundled **IsoBox QEMU 9.1.2** engine.

## Highlights

- **5 Switchable Desktop Styles**
  - **One DeX** (Samsung DeX bottom taskbar, launcher grid, right status pill)
  - **Ubuntu** (GNOME top bar & left vertical dock)
  - **KDE Plasma** (Breeze bottom panel & Kickoff-style menu)
  - **Pixel Desk** (Android 16 floating rounded pill shelf)
  - **Elementary** (Top menu bar, traffic-light window dots & floating dock)
- **Real Built-In Multi-Window Desktop Shell (`DesktopShell`)**
  - Draggable, resizable, minimizable, maximizable, snap-left/right windows
  - 9 working mini-apps: **Files**, **Terminal** (Alpine 3.21 PRoot / Android `sh`), **Web Browser** (`WebView`), **Android Apps** (real `PackageManager` launcher with Shizuku freeform support), **System Monitor** (live RAM sparkline, battery, storage, CPU, display/Shizuku/QEMU status), **Notes** (persisted JSON), **Calculator**, **Settings**, and **IsoBox QEMU Live Console**
- **Real-Time Test Lab (Zero Mockups)**
  - **VirtualDisplay**: Genuine Android `VirtualDisplay` + `Presentation` rendered onto a `TextureView` with live FPS, Display ID, resolution presets (`720p`, `1080p`, `1440p`, `16:10`, `Ultrawide`, `4:3`), DPI slider (`120`–`320`), touch & trackpad cursor modes
  - **IsoBox QEMU 9.1.2**: Bundled multi-arch QEMU (`x86_64`, `aarch64`, `ppc`, `arm`) via Alpine 3.21.3 + PRoot + pure-Kotlin `RfbClient` Unix socket display pipe, EDK2 OVMF firmware, parallel ISO downloader, and keyboard/Ctrl+Alt+Del controls
  - **Remote VNC**: Connect directly to an already-running IsoBox, Termux QEMU, or PC QEMU VNC server
- **Every Phone Brand Covered**
  - **External HDMI / DP Alt Mode / Miracast**: `DisplayController` projects `DesktopPresentation` onto connected monitors
  - **Wireless Smart TV Connection**: Real SSDP multicast + mDNS (`NsdManager`) TV scanner, manual IP prober, DLNA SOAP frame casting, OEM Smart View / Wireless Cast launcher, scannable ZXing QR pairing code, and dedicated 10-foot `/tv` browser receiver for **Google TV / Android TV / Chromecast**, **Samsung Smart TV (Tizen)**, **LG webOS**, **Fire TV**, **Roku TV**, **Hisense VIDAA**, and **Apple TV / AirPlay** (browser guidance)
  - **Wireless LAN Display Receiver**: Pure-Kotlin embedded HTTP + MJPEG receiver (`http://<phone-ip>:8080` and `/tv`) for Redmi, Vivo, Oppo, Poco, Realme, Moto G, and other USB 2.0 phones without wired video out
  - **On-Device Landscape DeX Mode** (`DesktopActivity`): Works directly on any phone or tablet with zero cables
  - **Optional Shizuku / Wireless ADB Freeform Engine**: Toggle `enable_freeform_support`, `force_resizable_activities`, `force_desktop_mode_on_external_displays`, and `enable_non_resizable_multi_window`, and launch real installed apps via `am start --display <id> --windowingMode 5`
  - **20-OEM Compatibility Doctor**: Auto-detects device brand, OS skin (One UI, HyperOS/MIUI, OriginOS/FuntouchOS, ColorOS, OxygenOS, Hello UI, MagicOS, etc.), DP Alt Mode likelihood, OEM-specific Shizuku quirks, and Developer Options / Cast / Battery deep links
- **Material 3 Expressive UI**
  - `MaterialExpressiveTheme`, `MotionScheme.expressive()`, dynamic wallpaper light/dark colors (Android 12+), `MaterialShapes` avatars, `ExpressiveGroupColumn/Row`, `LinearWavyProgressIndicator`, and `ContainedLoadingIndicator`

## Build & Test

```bash
gradle --no-daemon testDebugUnitTest assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## Credits

- Bundled QEMU 9.1.2, PRoot, Alpine Linux 3.21.3 rootfs, EDK2 OVMF firmware, ISO catalog/downloader, and pure-Kotlin RFB/VNC engine ported from [sniff-yt/IsoBox](https://github.com/sniff-yt/IsoBox) (MIT).
- Optional non-root system flags powered by [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API).
