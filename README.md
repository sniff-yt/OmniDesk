# OmniDesk

Universal **Material 3 Expressive** Android launcher & live OS runner for **Samsung, Xiaomi, Redmi, Poco, Vivo, iQOO, Oppo, OnePlus, Realme, Motorola, Pixel, Nothing, Honor, Huawei, Asus, Sony, Nokia/HMD, Infinix, Tecno, and other Android phones** — running **real operating systems only** (zero simulated/fake desktops).

## Highlights (v1.2.1)

- **Real OSes Only (Zero Fake Desktop)**
  - The legacy Compose desktop simulator and fake boot screen have been removed completely.
  - External HDMI / DP monitors (`RealOsPresentation`) and the Smart TV web receiver stream the **live framebuffer** from Native ARM64 Linux or QEMU.
- **Native ARM64 Linux Desktop (`PRoot` + Alpine 3.21.3 + TigerVNC `Xvnc`)**
  - Choose from **Openbox + Tint2**, **XFCE4**, **LXQt**, or **MATE** (includes `mate-session-manager`).
  - Automatic `/usr/bin/Xvnc` detection (with `Xtigervnc` fallback) and persistent install markers (`/root/.omnidesk_installed_<ENV>`) so the **Install** button switches straight to **Boot** as soon as installation finishes.
  - Logs `/tmp/xvnc.log` if the RFB display port times out, making troubleshooting straightforward.
- **Rooted Android PC OS & GUI Linux via Bundled IsoBox QEMU 9.1.2**
  - **Android-x86 9.0-r2 (Rooted · Built-in `su`)** — replaces the legacy preloaded Debian desktop VM; includes root shell via `Alt+F1` (or GRUB `DEBUG=2`).
  - **Bliss OS 16 FOSS (Android 13 PC)** — modern Android 13 desktop OS with taskbar mode (plus Bliss OS 15 FOSS in the catalog).
  - **Magisk v31.1 Root Kit** — one-tap download of official `Magisk-v31.1.apk` from `topjohnwu/Magisk` directly into `/isos`, alongside root verification snippets.
  - **Fast-Boot GUI Linux ISOs**: **TinyCore Linux 17.1** (26 MB FLWM desktop), **CorePlus 17.1** (276 MB multi-WM desktop), and **Alpine Virt 3.21.3**.
  - **Turbo Multi-Stream Downloader (`IsoDownloader`)**: Up to **8 parallel HTTP Range streams** with dynamic work-stealing segment splitting, 256 KB positional `FileChannel` writes, crash-safe `.omnipart.json` pause/resume manifests, sliding-window **MB/s + ETA**, automatic mirror refresh on expiry/retries, automatic legacy `.part` cleanup, and **HTTP 416 self-healing**.
  - **Remote VNC** tab to attach directly to an external IsoBox, Termux QEMU, or PC VNC session.
- **Wireless Smart TV & External Display Support**
  - **External HDMI / DP Alt Mode / Miracast**: `DisplayController` projects the live `RfbClient` bitmap via `RealOsPresentation`.
  - **Smart TV Discovery & Casting**: SSDP multicast + mDNS (`NsdManager`) scanner, manual IP probe, DLNA SOAP casting, OEM Smart View / Wireless Cast launcher, ZXing QR pairing code, and 10-foot `/tv` browser receiver for **Google TV / Android TV**, **Samsung Tizen**, **LG webOS**, **Fire TV**, **Roku TV**, **Hisense VIDAA**, and **Apple TV / AirPlay** guidance.
  - **Embedded LAN Streamer**: Pure-Kotlin HTTP + MJPEG receiver (`http://<phone-ip>:8080` and `/tv`) with click and key forwarding (`ESC`, `SUPER`, `TAB`, `ENTER`, `Ctrl+Alt+Del`).
- **Optional Shizuku / Wireless ADB Freeform Engine & 20-OEM Doctor**
  - Toggle `enable_freeform_support`, `force_resizable_activities`, `force_desktop_mode_on_external_displays`, and `enable_non_resizable_multi_window` without root, and launch installed apps via `am start --display <id> --windowingMode 5`.
  - Auto-detects 20 phone brands, OS skin, DP Alt Mode likelihood, Shizuku quirks, and system settings deep links.
- **Material 3 Expressive UI**
  - `MaterialExpressiveTheme`, `MotionScheme.expressive()`, dynamic light/dark colors (Android 12+), `MaterialShapes` avatars, `ExpressiveGroupColumn/Row`, `LinearWavyProgressIndicator`, and `ContainedLoadingIndicator`.

## Build & Test

```bash
gradle --no-daemon testDebugUnitTest assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## Credits

- Bundled QEMU 9.1.2, PRoot, Alpine Linux 3.21.3 rootfs, EDK2 OVMF firmware, ISO catalog/downloader, and pure-Kotlin RFB/VNC engine ported from [sniff-yt/IsoBox](https://github.com/sniff-yt/IsoBox) (MIT).
- Optional non-root system flags powered by [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API).
- Official [Magisk](https://github.com/topjohnwu/Magisk) APK downloaded directly from upstream GitHub Releases.
