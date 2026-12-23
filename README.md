<div align="center">

<img src="docs/media/nens_companion_icon.png" alt="Nens Companion" width="108" />

# Nens Companion

**Pure `#000000` OLED Android Companion (`v5.5.0`) for [Nens on Windows (`v1.7.0`)](https://github.com/lithooo/Nens).**

[![Release](https://img.shields.io/badge/Download-v5.5.0-34D399?style=for-the-badge)](https://github.com/lithooo/Nens-Companion/releases/tag/v5.5.0)
[![CI](https://img.shields.io/github/actions/workflow/status/lithooo/Nens-Companion/ci.yml?branch=main&style=for-the-badge&label=CI)](https://github.com/lithooo/Nens-Companion/actions/workflows/ci.yml)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(SDK%2026--35)-34D399?style=for-the-badge&logo=android)](https://github.com/lithooo/Nens-Companion/releases/latest)
[![Windows Host](https://img.shields.io/badge/Windows%20Host-Nens%20v1.7.0-38BDF8?style=for-the-badge&logo=windows)](https://github.com/lithooo/Nens)
[![License: MIT](https://img.shields.io/badge/License-MIT-94A3B8?style=for-the-badge)](LICENSE)

<br />

<a href="https://github.com/lithooo/Nens-Companion/releases/download/v5.5.0/NensCompanion-v5.5.0.apk"><img src="https://img.shields.io/badge/Download_APK-NensCompanion_v5.5.0-10B981?style=for-the-badge&logo=android" alt="Download Signed APK" /></a>&nbsp;
<a href="https://github.com/lithooo/Nens/releases/latest"><img src="https://img.shields.io/badge/Get_Windows_Host-Nens_v1.7.0-0EA5E9?style=for-the-badge&logo=windows" alt="Get Windows Host" /></a>

</div>

---

**Nens Companion** pairs seamlessly with **[Nens for Windows](https://github.com/lithooo/Nens)** in an authentic `#000000` Obsidian OLED Jetpack Compose interface — delivering `AES-256-GCM` encrypted 4-route continuity (`USB ADB`, `Local Wi-Fi`, `Tailscale`, `Cloudflare Tunnel`), hardware-accelerated desktop streaming & direct full-canvas 3-finger trackpad control, PC audio streaming with instant output hot-swap, home-screen PC status widgets, document PDF scanning, and instant file/clipboard sync.

> [!TIP]
> Connect over **USB ADB**, **Local Wi-Fi**, **Tailscale**, or **Cloudflare Tunnel** — **Nens Companion** benchmarks all 4 routes in parallel and automatically picks the fastest healthy path.

---

## Showcase (`v5.4.0`)

<div align="center">

| Home (`2×2` Quick Actions & Specular Depth) | Remote Media & Stacked Audio Output | Direct Full-Canvas Trackpad |
| :---: | :---: | :---: |
| <img src="docs/media/home_v54.png" alt="Home Screen v5.4.0" width="240" /> | <img src="docs/media/remote_v54.png" alt="Remote Media and Audio Output v5.4.0" width="240" /> | <img src="docs/media/trackpad_v54.png" alt="Direct Full-Canvas Trackpad v5.4.0" width="240" /> |
| *Circular accent badges, specular rims & `2×2` continuity grid* | *Luminous Control-Center sliders & live Windows audio endpoints* | *Opens straight into full-canvas Touch + `Focus` immersion pill* |

<br />

| PC Files Browser | Permissions Health & Security |
| :---: | :---: |
| <img src="docs/media/pc_files_demo.png" alt="PC Files Browser" width="240" /> | <img src="docs/media/settings_demo.png" alt="Permissions Health and Settings v5.4.0" width="240" /> |
| *Browse, thumbnail, search & download Windows files* | *Bilingual EN/AR RTL, permission tiles & strict encryption* |

</div>

---

## What's New in `v5.5.0` (`versionCode = 17`)

- **Full "This PC" File Explorer**: Browse every mounted Windows drive (`C:`, `D:`, `E:`, etc.) with volume labels & storage usage bars, Quick Access shortcuts (`Desktop`, `Downloads`, `Documents`, `Pictures`, `User Profile`), clickable Breadcrumb Navigation, direct upload into the open folder, and clean HTTP `403` handling for protected Windows system folders.
- **Bulletproof Multi-Transport Engine & WebSocket Keepalive**: Parallel `/health` probing across **LAN**, **Tailscale**, and **Cloudflare Tunnel** (`LAN -> Tailscale -> Cloudflare`), automatic endpoint refresh, RFC 6455 WebSocket keepalive matching PC's `18s` Ping / `50s` idle timeout, instant network-switch reconnect, live transport pill badge (`Reconnecting...`, `LAN`, `Tailscale`, `Cloudflare Tunnel`), and one-tap **Re-probe Route**.
- **Full Nens `v1.7.0` Feature Sync**: Laptop Battery Health (live Watts, remaining time, 80%/20% alerts), Focus Distraction Guard (`Toggle` / `Snooze 5m`), Screen Recorder controls (`Start`/`Stop`/`Pause`, `Include Nens`, `GIF Mode`), Live Ticker card (`Cycle Mode` / `Refresh`), and live PC Clipboard + Screenshot preview with **Copy**, **Save**, and **Undo PC**.

---

## Highlights

| Area | What You Get |
| :--- | :--- |
| **2026 Obsidian OLED UI** | Pure `#000000` canvas, `#0C0C0F` / `#15151A` squircles with `0.75dp` top-edge specular rims, tabular numerals, spring-gliding navigation pill, and English / Arabic (`العربية`) RTL mirroring. |
| **Direct Full-Canvas Trackpad** | Hardware-accelerated H.264 / MJPEG desktop streaming with live bandwidth telemetry, `Pad` & `Direct Touch` modes, 2-finger scroll/right-click, 3-finger gestures, shortcut bar, and optional Focus immersion mode. |
| **Media & Audio Command** | Album-art media pager with swipe-dismissible lockscreen controls, stacked Windows audio output switcher, per-app volume mixer, PC-to-phone audio streaming, and double-confirmed PC power controls. |
| **Continuity Toolkit** | Sandboxed PC file browser with live thumbnails, bidirectional clipboard & pinned snippets vault, two-way Focus timer + 9-channel ambient sound mixer, synced notes, multi-page PDF scanner, voice memos, wireless webcam, and Glance home widget. |
| **Zero-Trust Security** | End-to-end `AES-256-GCM` payload & chunked stream encryption with replay protection, optional Strict Encryption Mode, multi-PC profile switching, and 1-tap token wipe. |

---

## Encrypted 4-Route Continuity

```mermaid
flowchart LR
    PH["Android (Nens Companion v5.5.0)"]
    R1["USB ADB · Wired"]
    R2["Local Wi-Fi · LAN"]
    R3["Tailscale · Mesh"]
    R4["Cloudflare · HTTPS 443"]
    PC["Windows PC (Nens v1.7.0)"]

    PH <-->|"AES-256-GCM"| R1 <--> PC
    PH <-->|"AES-256-GCM"| R2 <--> PC
    PH <-->|"AES-256-GCM"| R3 <--> PC
    PH <-->|"AES-256-GCM"| R4 <--> PC
```

> [!NOTE]
> Android 10+ restricts background clipboard reads; grant accessibility-free clipboard sync once via `adb` (`READ_LOGS`) or enable the explicit Copy-action listener in **Settings → Permissions Health**.

---

<details>
<summary><strong>Quick Start, Permissions & 4-Route Pairing</strong></summary>

### Install & Permissions
1. Install **[Nens `v1.7.0` on Windows](https://github.com/lithooo/Nens/releases/latest)**.
2. Download and install the signed **`NensCompanion-v5.5.0.apk`** from **[Releases](https://github.com/lithooo/Nens-Companion/releases/tag/v5.5.0)** (Android 8.0+, SDK 26–35).
3. Open **Settings → Permissions Health** to review:
   - **Notifications:** Mirrors phone notifications to Windows with inline Quick Reply.
   - **Battery Unrestricted:** Prevents OEM Doze from sleeping background sync.
   - **Gallery:** Enables screenshot auto-sync and media picker thumbnails.
   - **Clipboard Sync (Accessibility-Free Option):**
     ```powershell
     adb shell pm grant com.mynotch.companion android.permission.READ_LOGS
     ```

### 4-Route Pairing
1. **USB ADB (Zero-Latency Wired):** Connect over USB-C with `adb reverse tcp:47821 tcp:47821`.
2. **Local Wi-Fi (Instant LAN):** Connect both devices to the same Wi-Fi, ensure port `47821` is allowed in Windows Firewall, and tap **Scan QR**.
3. **Tailscale Mesh:** Sign into **[Tailscale](https://tailscale.com/download)** on both devices and rescan your pairing QR code.
4. **Cloudflare Tunnel (4G/5G Failover):** Enable **Cloudflare Tunnel** in Windows **Nens Settings → Phone Drop**.

</details>

<details>
<summary><strong>Build from Source</strong></summary>

1. Configure **JDK 17+** (`JAVA_HOME`) and **Android SDK 36** (`ANDROID_HOME`).
2. *(Optional Release Signing)* Set `nens.storeFile`, `nens.storePassword`, `nens.keyAlias`, and `nens.keyPassword` in git-ignored `local.properties` (or `NENS_KEYSTORE_*` environment variables); otherwise Gradle uses debug signing.
3. Run tests, lint, and release APK build:
   ```powershell
   .\gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --no-daemon
   ```
4. Output APK: `app/build/outputs/apk/release/app-release.apk`.

</details>

<details>
<summary><strong>Technical Architecture</strong></summary>

- **UI & Performance:** 100% Jetpack Compose (`Material 3`, Glance home-screen widgets, compiled DEX Baseline Profiles, R8 minification & resource shrinking).
- **Streaming & Continuity:** Hardware `MediaCodec` H.264 + MJPEG decoder, chunked `AES-256-GCM` upload/download streams, parallel 4-route latency benchmarking, and Room/DataStore persistence.

</details>
