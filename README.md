<div align="center">

# Nens Companion

**Pure OLED Android Companion (`v3.0.0` / `v0.70-alpha`) for [Nens on Windows](https://github.com/lithooo/Nens).**

[![Release](https://img.shields.io/badge/Release-Alpha%20v0.70-34D399?style=for-the-badge)](https://github.com/lithooo/Nens-Companion/releases/tag/v0.70-alpha)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(SDK%2026--36)-34D399?style=for-the-badge&logo=android)](https://github.com/lithooo/Nens-Companion/releases/tag/v0.70-alpha)
[![Kotlin](https://img.shields.io/badge/Built%20With-Native%20Kotlin-A855F7?style=for-the-badge&logo=kotlin)](#build-from-source)
[![Desktop](https://img.shields.io/badge/Windows%20Host-Nens-38BDF8?style=for-the-badge&logo=windows)](https://github.com/lithooo/Nens)
[![License: MIT](https://img.shields.io/badge/License-MIT-94A3B8?style=for-the-badge)](LICENSE)

</div>

---

**Nens Companion** pairs natively with **[Nens for Windows](https://github.com/lithooo/Nens)** in a pure `#000000` OLED UI — delivering encrypted LAN continuity, live DXGI desktop streaming & precision trackpad input, lockscreen media control, per-app Windows volume mixing, low-latency PC audio streaming, wireless webcam streaming, multi-page document-to-PDF scanning, and bidirectional clipboard/file sync.

<div align="center">
<img src="docs/media/android-companion.png" alt="Nens Companion OLED UI" width="320" />
</div>

---

## Flagship Features (`v3.0.0` / `v0.70-alpha`)

- **Bento Grid `Home` Tab & Spring Floating Nav**: Pure `#000000` OLED Hero Connection & PC Battery card, Live Mini Media card, 2-column Bento quick actions, real local thumbnails in **Recent Transfers**, and a spring-animated (`OvershootInterpolator`) sliding bottom nav capsule.
- **Lockscreen PC Media Controller + Real Album Art**: `MediaSession` + `Notification.MediaStyle` synced with active PC playback for Play/Pause/Next/Prev from your Android lockscreen and Bluetooth headsets, plus `68dp` squircle album art (`GET /remote/album-art`) and a horizontal swipeable session pager in `Remote`.
- **Per-App Volume Mixer (`Remote` Tab)**: Control Chrome, Spotify, Discord, and individual Windows audio apps independently via borderless `AppleCapsuleSliderView` sliders & mute toggles (`GET /remote/app-volumes`, `POST /remote/app-volume`).
- **PC Audio → Phone Headphones**: Stream 24 kHz stereo PCM system audio directly from Windows (`GET /remote/audio/stream`) to Android `AudioTrack` with a low-latency jitter buffer.
- **PC Focus & 9-Channel Ambient Mixer**: Control your Windows Pomodoro timer (`15m`/`25m`/`45m`/`60m`, start/pause/reset), Deep Focus DND, saved custom mixes, and all 9 simultaneous ambient sounds (`GET /remote/focus/status`, `POST /remote/focus/action`).
- **PC Clipboard History Viewer**: Browse the last 15 PC clipboard items (`GET /remote/clipboard-history`) with search filtering and 1-tap loop-suppressed copy to your phone.
- **PC Files Browser with Real Thumbnails, Search & Sort**: Browse sandboxed `Downloads` & `Desktop` folders with an `8MB` `LruCache` fetching live PC image/shell thumbnails (`GET /remote/file-thumb`), borderless search bar, and `Newest`/`Name`/`Size` sorting.
- **Live Screen Stream, Trackpad Halo & Layered Haptics**: Low-latency MJPEG desktop stream with `Smooth` / `Sharp` quality toggle pill, **Cyan Drag-Lock glow halo** under your finger, layered tactile haptics (tap, double-tick drag-lock, zoom boundary detents), Direct Touch mode, and Arabic/English Unicode keyboard + 12-chip shortcut bar.
- **Wireless Phone Webcam & Document Scanner → PDF**: Stream CameraX JPEG frames (`480p Fast` / `720p HD`, Front/Rear flip) live into Windows Nens `Mirror` tab (`POST /remote/webcam-frame`), or snap multi-page enhanced A4 PDFs directly to PC Shelf (`Scan Doc → PDF`).
- **Bidirectional AES-256-GCM Encryption & Adaptive Heartbeat**: Encrypts LAN JSON/payload traffic using `SHA-256(pair_token)` + random 12-byte IV (`X-Nens-Enc: aes256gcm`, `X-Nens-Nonce`), slows heartbeat polling while screen is off (`ACTION_SCREEN_OFF` 120s / `ACTION_SCREEN_ON` 25s), and provides a **Unified Permissions Health Card** + one-tap Battery Optimization Exemption.

---

## Installation & Permissions Setup

1. Install **[Nens on Windows](https://github.com/lithooo/Nens/releases/tag/v0.70-alpha)** first (`Nens.exe`).
2. Download **`NensCompanion-v0.70-alpha.apk`** from **[Releases](https://github.com/lithooo/Nens-Companion/releases/tag/v0.70-alpha)** and install it on Android 8.0+ (allow *"Install unknown apps"* if prompted).
3. Open **Settings** inside `Nens Companion` and check the **Permissions Health** card at the top — tap any amber dot to jump straight to its setting:
   - **Access (Accessibility Service):** Enables background Phone → PC copy detection strictly on explicit Copy events (never selection events).
   - **Overlay (Display Over Other Apps):** Allows Android 10+ background clipboard reading safely.
   - **Notifs (Notification Access):** Mirrors Android notifications into the Windows Notch with inline Quick Reply.
   - **Battery (Unrestricted Background):** One-tap exemption preventing Samsung One UI / OEM battery killers from sleeping the sync listener.
   - *(Optional ADB for Power Users)*: `adb shell pm grant com.mynotch.companion android.permission.READ_LOGS`

---

## Companion Pairing Guide (3 Seamless Paths)

1. **Local Wi-Fi (Instant):** Put Windows PC and Android phone on the same Wi-Fi network -> open `Nens Settings → Phone Drop` on Windows (click **Auto-Fix Firewall** if needed) -> tap **Scan QR** in `Nens Companion`. UDP discovery self-heals DHCP IP changes.
2. **Cloudflare Tunnel (HTTPS 443):** Place `cloudflared.exe` in `%LOCALAPPDATA%\MyNotch\bin\` and enable **Cloudflare Remote Tunnel** on Windows -> `Nens` pushes updated HTTPS tunnel URLs automatically over 4G/5G.
3. **Tailscale Mesh (`100.64.0.0/10`):** Sign in to **[Tailscale](https://tailscale.com/download)** on both devices (disable key expiry recommended) and scan the QR code once so `Nens Companion` keeps your static `100.x.y.z` fallback route ready anytime.

---

## Build from Source

1. Open this folder in **Android Studio** or set `ANDROID_HOME` and `JAVA_HOME` (JDK 17+).
2. Build release APK via Gradle:
   ```powershell
   gradle :app:assembleRelease
   ```
3. Signed APK output: `app/build/outputs/apk/release/app-release.apk`.

---

## Companion Windows Host

- Windows Desktop Repository: **[github.com/lithooo/Nens](https://github.com/lithooo/Nens)**
