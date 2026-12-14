<div align="center">

<img src="docs/media/nens_companion_icon.png" alt="Nens Companion OLED Icon" width="112" />

# Nens Companion

**Pure `#000000` OLED Jetpack Compose Android Companion (`v5.3.0`) for [Nens on Windows (`v1.0.0`)](https://github.com/lithooo/Nens).**

[![Release](https://img.shields.io/github/v/release/lithooo/Nens-Companion?style=for-the-badge&color=34D399)](https://github.com/lithooo/Nens-Companion/releases)
[![CI](https://github.com/lithooo/Nens-Companion/actions/workflows/ci.yml/badge.svg)](https://github.com/lithooo/Nens-Companion/actions/workflows/ci.yml)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(SDK%2026--35)-34D399?style=for-the-badge&logo=android)](https://github.com/lithooo/Nens-Companion/releases)
[![Kotlin](https://img.shields.io/badge/Built%20With-Kotlin%20%2B%20Compose-A855F7?style=for-the-badge&logo=kotlin)](#build-from-source)
[![Desktop](https://img.shields.io/badge/Windows%20Host-Nens%20v1.0.0-38BDF8?style=for-the-badge&logo=windows)](https://github.com/lithooo/Nens)
[![License: MIT](https://img.shields.io/badge/License-MIT-94A3B8?style=for-the-badge)](LICENSE)

</div>

---

**Nens Companion** pairs seamlessly with **[Nens for Windows](https://github.com/lithooo/Nens)** in an authentic `#000000` OLED Jetpack Compose interface — delivering AES-256-GCM v2 encrypted 4-route continuity (`USB ADB`, `Local Wi-Fi`, `Tailscale`, `Cloudflare Tunnel`), hardware-accelerated **H.264 / MJPEG desktop streaming & unified Trackpad**, **PC Audio → Phone** streaming with WASAPI output hot-swap & per-app volume mixing, **Glance** home-screen PC status widget, lockscreen SMTC media controls, multi-page PDF document scanning, wireless webcam streaming, and bidirectional clipboard/file sync.

---

## Live Screenshots (`v5.3.0`)

<div align="center">

| Home (`2×2` Quick Actions) | 4-Route Latency Benchmark | Remote & Stacked Audio Output |
|:---:|:---:|:---:|
| <img src="docs/media/home_v53.png" alt="Home Screen" width="240" /> | <img src="docs/media/route_benchmark_v53.png" alt="4-Route Latency Benchmark" width="240" /> | <img src="docs/media/remote_v53.png" alt="Remote and Stacked Audio Output" width="240" /> |

| Unified Trackpad | Stream & Bitrate Settings | PC Files & Settings |
|:---:|:---:|:---:|
| <img src="docs/media/trackpad_v53.png" alt="Unified Trackpad" width="240" /> | <img src="docs/media/trackpad_settings_v53.png" alt="Stream Settings" width="240" /> | <img src="docs/media/pc_files_v53.png" alt="PC Files" width="240" /> |

</div>

---

## What's New in `v5.3.0` (`versionCode = 15`)

- **Official Nens Brand Icon & Monochrome Notification Icon**: Custom winking liquid-notch OLED adaptive launcher icon (`#000000` background + crisp foreground safe zone) and monochrome `ic_stat_nens` notification silhouette.
- **4-Route Latency Benchmark + Genuine USB ADB Detection**: Parallel latency benchmarking across **USB ADB**, **Local Wi-Fi**, **Tailscale**, and **Cloudflare Tunnel**, reporting genuine `Disconnected` state whenever USB is unplugged instead of stale `127.0.0.1` loopback hits.
- **Home `2×2` Quick Actions & Clean Layout**: Replaces horizontal action pill scrolling with a balanced `2×2` quick-action grid (`Send Files`, `Push Clipboard`, `Voice Memo`, `Scan PDF`) and removes the redundant floating mini media bar.
- **Stacked Remote Audio Output Selector**: Clean vertical endpoint cards with active green highlighting so switching speakers/headphones never jumps off-screen, paired with seamless Windows WASAPI switchover keepalives in `Nens v1.0.0`.
- **Unified Single Trackpad & Explicit Bandwidth Targets**: Merges embedded + expanded control cleanly into one unified Trackpad tab (`Expand` collapses the bottom navigation bar in-place) with a decluttered **Stream & Trackpad Settings** sheet displaying explicit bandwidth targets (`Low ~300 KB/s`, `Balanced ~800 KB/s`, `Ultra ~2 MB/s`).

---

## Core Capabilities

- **Obsidian OLED Compose UI & Baseline Profiles**: Pure `#000000` canvas, `#111114`/`#18181C`/`#222228` squircles with `0.5.dp` hairline rims, tabular numerals (`tnum`), gesture-driven **`NensCapsuleSlider`**, spring-gliding **`NensSpringBottomBar`**, shimmer skeletons, and compiled DEX **Baseline Profile** optimization.
- **MediaCodec H.264 + MJPEG Screen Stream & 3-Finger Trackpad**: Low-latency Windows desktop streaming with live **`StreamBandwidthMeter`** (`FPS · rate · total`), `Pad` / `Direct Touch` modes, drag-lock cyan halo, 2-finger scroll/right-click, 3-finger swipe navigation/middle-click, and collapsible `⌨` keyboard/shortcut bar.
- **Audio & Media Command Center**: Real album art (`GET /remote/album-art`) with swipeable SMTC session pager, swipe-dismissible `MediaStyle` lockscreen notification, Volume & Brightness sliders, stacked **Audio Output** switcher, **Per-App Volume Mixer**, **PC Audio → Phone** stream, and double-confirmed **PC Power & Shutdown Timer**.
- **Continuity Tools & Home Widget**: **PC Files** browser (live thumbnails, search & sort), **PC Clipboard** history (1-tap echo-suppressed copy), **Focus & 9-Channel Ambient Mixer**, synced **Quick Notes**, **Scan Doc → PDF**, **Voice Memo**, **Wireless Webcam**, **Transform Studio** OS share target, and Jetpack **Glance** PC Status & Battery widget.
- **AES-256-GCM v2 Security**: Enforces `X-Nens-Enc: aes256gcm-v2` with timestamp/nonce AAD replay protection, optional **Strict Encryption Mode**, TLS hostname verification, multi-PC profile switching, and 1-tap `Unpair & Clear Token`.

---

## Installation & Permissions Setup

1. Install **[Nens v1.0.0 on Windows](https://github.com/lithooo/Nens/releases)** (`Nens-v1.0.0-Setup.exe` or Portable ZIP).
2. Download the signed **`NensCompanion-v5.3.0.apk`** from **[Releases](https://github.com/lithooo/Nens-Companion/releases)** and install it on Android 8.0+ (SDK 26–35).
3. Open **Settings** inside `Nens Companion` and review the **Permissions Health** card:
   - **Notifications (Notification Listener)**: Mirrors phone notifications to Windows Nens with inline Quick Reply.
   - **Battery Unrestricted**: Prevents One UI / OEM Doze from sleeping background sync.
   - **Gallery**: Enables screenshot auto-sync and media picker thumbnails.
   - **Clipboard Sync**: Works via Accessibility Service (explicit Copy actions only) **or** accessibility-free `READ_LOGS` mode:
     ```powershell
     adb shell pm grant com.mynotch.companion android.permission.READ_LOGS
     ```

---

## Companion Pairing Guide (4 Routes)

1. **USB ADB (Zero-Latency Wired)**: Plug your phone into Windows over USB-C and forward port `47821` (automatic when running `adb reverse tcp:47821 tcp:47821`) — `Nens Companion` detects genuine USB power state automatically.
2. **Local Wi-Fi (Instant LAN)**: Ensure both devices share the same Wi-Fi network, click **Allow Nens in Windows Firewall (Port 47821)** in `Nens Settings → Phone Drop` (the Inno Setup installer also adds this automatically), and tap **Scan QR**. UDP discovery self-heals DHCP IP changes.
3. **Tailscale Mesh (`100.64.0.0/10`)**: Sign in to **[Tailscale](https://tailscale.com/download)** on both Windows and Android so your private `100.x.y.z` route stays ready anywhere.
4. **Cloudflare Tunnel (HTTPS 443)**: Enable **Cloudflare Remote Tunnel** in `Nens Settings → Phone Drop` on Windows (`cloudflared.exe`) for zero-port-forwarding cellular 4G/5G failover.

---

## Build from Source

1. Open in **Android Studio** or ensure **JDK 17+** (`JAVA_HOME`) and **Android SDK 36** (`ANDROID_HOME`) are configured.
2. *(Optional Release Signing)* Provide `nens.storeFile`, `nens.storePassword`, `nens.keyAlias`, and `nens.keyPassword` in git-ignored `local.properties` (or `NENS_KEYSTORE_PATH`, `NENS_KEYSTORE_PASSWORD`, `NENS_KEY_ALIAS`, `NENS_KEY_PASSWORD` environment variables); otherwise Gradle uses debug signing.
3. Run unit tests, lint, and build:
   ```powershell
   gradle :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --no-daemon
   ```
4. Signed APK output: `app/build/outputs/apk/release/app-release.apk`.

---

## Companion Windows Host

- Windows Desktop Repository: **[github.com/lithooo/Nens](https://github.com/lithooo/Nens)**
