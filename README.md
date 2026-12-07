<div align="center">

# Nens Companion

**Pure OLED Jetpack Compose Android Companion (`v4.0.0`) for [Nens on Windows](https://github.com/lithooo/Nens).**

[![Release](https://img.shields.io/badge/Release-v4.0.0-34D399?style=for-the-badge)](https://github.com/lithooo/Nens-Companion/releases)
[![CI](https://github.com/lithooo/Nens-Companion/actions/workflows/ci.yml/badge.svg)](https://github.com/lithooo/Nens-Companion/actions/workflows/ci.yml)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(SDK%2026--36)-34D399?style=for-the-badge&logo=android)](https://github.com/lithooo/Nens-Companion/releases)
[![Kotlin](https://img.shields.io/badge/Built%20With-Native%20Kotlin-A855F7?style=for-the-badge&logo=kotlin)](#build-from-source)
[![Desktop](https://img.shields.io/badge/Windows%20Host-Nens-38BDF8?style=for-the-badge&logo=windows)](https://github.com/lithooo/Nens)
[![License: MIT](https://img.shields.io/badge/License-MIT-94A3B8?style=for-the-badge)](LICENSE)

</div>

---

**Nens Companion** pairs natively with **[Nens for Windows](https://github.com/lithooo/Nens)** in a pure `#000000` OLED UI — delivering encrypted LAN continuity, live DXGI desktop streaming & landscape precision trackpad control, lockscreen media control, per-app Windows volume mixing & audio output switching, low-latency PC audio streaming, wireless webcam streaming, smart auto-cropped multi-page document-to-PDF scanning, and bidirectional clipboard/file sync.

<div align="center">
<img src="docs/media/android-companion.png" alt="Nens Companion OLED UI" width="320" />
</div>

---

## Flagship Features (`v4.0.0`)

- **Full Jetpack Compose iOS-Grade OLED Redesign (`ui/theme/`, `ui/components/`, `ui/screens/`)**: Pure `#000000` OLED canvas (`enableEdgeToEdge()`) with `#121214`/`#1A1A1D` borderless squircle cards, `0.75.dp` hairline rims, tabular numerals (`tnum`), `120Hz` gesture-driven **`NensCapsuleSlider`** (`10.dp → 18.dp` spring thickness + haptic detents), spring-gliding **`NensSpringBottomBar`**, diagonal **`NensShimmerBox`** placeholders, iOS **`NensConfirmSheet`** modal bottom sheets, and live **`NensStatusPill`** route/encryption badges.
- **Unified Compose Screens Across Main Tabs & Tools**:
  - **`HomeScreen`**: `PullToRefreshBox`, Hero Connection / PC Battery / Live Mini Media Bento cards, 2-column Bento Quick Tools (`PC Files`, `PC Clipboard`, `Focus Mixer`, `Scan Doc -> PDF`, `Wireless Cam`, `Voice Memo`, `Quick Screenshot`, `Send Files`, `Push Clipboard`, `Live Screen & Pad`), and Recent Transfers with real local thumbnails.
  - **`RemoteScreen`**: Smooth `AnimatedContent` transition between Smart Offline (`Wake PC (Start)` Magic Packet + 2s/30s auto-reconnect) and Online Now Playing Hero (`72.dp` real album art, luminance-clamped `ambient_rgb` radial glow, `HorizontalPager` SMTC sessions, **PC Audio → Phone** stream toggle), Volume & Brightness `NensCapsuleSlider`s, Audio Output Switcher chips, and `ModalBottomSheet`s for **Per-App Volume Mixer** (live VU peak bars + mute) and double-confirmed **PC Power Controls** (`Lock`, `Display Off`, `Sleep`, `Restart`, `Shutdown`).
  - **`TrackpadScreen` & `SettingsScreen`**: Embedded precision Trackpad (`AndroidView` w/ Cyan Drag-Lock halo + collapsible `⌨` keyboard/shortcut bar + Direct Touch + `TrackpadActivity` fullscreen launch), plus Settings Unified Permissions Health (`Notifications`, `Clipboard Sync`, `Battery Unrestricted`, `Gallery`), **`Strict AES-256-GCM Only`** switch, **`Unpair & Clear Token`**, and expandable 6-tool AES-GCM Test Lab.
  - **`PcFilesActivity`, `ClipboardHistoryActivity` & `FocusMixerActivity`**: All rewritten cleanly in shared `NensTheme` Jetpack Compose (preserving `8MB` `LruCache` thumbnails, borderless search/sort, echo-suppressed clipboard copy, and 9-channel Pomodoro/Focus controls).
- **AES-256-GCM v2 (`aes256gcm-v2`), AAD Replay Guard & Strict Mode**: `CryptoHelper`, `HybridClient`, and `MyNotchReceiverService` bind `X-Nens-Enc: aes256gcm-v2`, `X-Nens-Nonce`, and `X-Nens-Ts` (`±30s` skew window + bounded 2048-entry `NonceReplayCache`) with `cipher.updateAAD("<METHOD> <path_only>|<ts_secs>")`, backward-compatible `v1` fallback when Strict Mode is off, HTTP `426` enforcement when Strict Encryption is enabled, and clean 1-tap `Unpair & Clear Token` state reset.
- **Remote Brightness, PC Shutdown/Restart, Wake-on-LAN & Smart Offline UI**: Supports Windows LCD/DDC-CI screen brightness control, delayed PC **Restart** / **Shutdown**, and IEEE 802.3 **Wake-on-LAN** Magic Packets (`WakeOnLanHelper`).

- **Bento Grid `Home` Tab, Pull-to-Refresh & Swipe Tabs**: Pure `#000000` OLED Hero Connection & PC Battery card, Live Mini Media card, 2-column Bento quick actions, real local thumbnails in **Recent Transfers**, OLED `SwipeRefreshLayout` pull-to-refresh on `Home` & `Remote`, horizontal swipe navigation between tabs, and a spring-animated (`OvershootInterpolator`) floating bottom nav capsule.
- **Lockscreen PC Media Controller + Real Album Art**: `MediaSession` + `Notification.MediaStyle` synced with active PC playback for Play/Pause/Next/Prev from your Android lockscreen and Bluetooth headsets, plus `68dp` squircle album art (`GET /remote/album-art`), enhanced Dynamic Album Tint luminance clamping, and a horizontal swipeable session pager in `Remote`.
- **Jitter-Free Sliders, Per-App Mixer & Audio Output Switcher (`Remote` Tab)**: Control Chrome, Spotify, Discord, and individual Windows audio apps smoothly with drag-locked `AppleCapsuleSliderView` sliders (`isDragging` + commit grace preventing snap-back), switch Windows playback endpoints on the fly via the **Audio Output Switcher** chip strip (`GET /remote/audio-outputs`, `POST /remote/audio-output`), and use double-confirmation OLED safety dialogs before `Lock PC`, `Display Off`, or `Sleep`.
- **PC Audio → Phone Headphones**: Stream 24 kHz stereo PCM system audio directly from Windows (`GET /remote/audio/stream`) to Android `AudioTrack` with a low-latency jitter buffer.
- **PC Focus & 9-Channel Ambient Mixer**: Control your Windows Pomodoro timer (`15m`/`25m`/`45m`/`60m`, start/pause/reset), Deep Focus DND, saved custom mixes, and all 9 simultaneous ambient sounds (`GET /remote/focus/status`, `POST /remote/focus/action`).
- **PC Clipboard History Viewer**: Browse the last 15 PC clipboard items (`GET /remote/clipboard-history`) with borderless search filtering and 1-tap loop-suppressed copy to your phone.
- **PC Files Browser with OLED Shimmer, Search & Sort**: Browse sandboxed `Downloads` & `Desktop` folders with an `8MB` `LruCache` fetching live PC image/shell thumbnails (`GET /remote/file-thumb`) over smooth **`OledShimmerView`** skeleton placeholders, `SwipeRefreshLayout`, borderless search bar, and `Newest`/`Name`/`Size` sorting.
- **Landscape Trackpad, Collapsible Keyboard & Cyan Halo**: Low-latency MJPEG desktop stream (with live Windows cursor overlay) and `Smooth` / `Sharp` toggle, full **Landscape orientation** with edge-to-edge canvas + translucent right control rail, collapsible spring-animated floating `⌨` keyboard/shortcut bar, **Cyan Drag-Lock glow halo**, layered haptics, and Direct Touch mode.
- **Smart Document Scanner (`Color` / `B&W Doc` / `Compact PDF`) & Wireless Webcam**: Stream CameraX JPEG frames (`480p Fast` / `720p HD`, Front/Rear flip) live into Windows Nens `Mirror` tab (`POST /remote/webcam-frame`), or snap multi-page documents with **`Color`**, **`B&W Doc`**, or **`Compact PDF`** presets and luminance-projection **`autoCropDocument`** straight to PC Shelf.
- **Strict TLS Hostname Verification, Dedicated Release Signing & CI**: Enforces HTTPS hostname verification on TLS sockets alongside AES-256-GCM LAN payload encryption (`X-Nens-Enc: aes256gcm`), supports release keystore injection via git-ignored `local.properties` or CI environment variables, and runs automated Gradle debug build & lint checks on GitHub Actions CI.

---

## Installation & Permissions Setup

1. Install **[Nens on Windows](https://github.com/lithooo/Nens/releases)** first (`Nens.exe`).
2. Download the latest **`NensCompanion` APK** from **[Releases](https://github.com/lithooo/Nens-Companion/releases)** and install it on Android 8.0+ (allow *"Install unknown apps"* if prompted).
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
2. *(Optional for Release Signing)* Supply `nens.storeFile`, `nens.storePassword`, `nens.keyAlias`, and `nens.keyPassword` in git-ignored `local.properties` (or `NENS_KEYSTORE_PATH` / `NENS_KEYSTORE_PASS` / `NENS_KEY_ALIAS` / `NENS_KEY_PASS` env vars); otherwise Gradle falls back cleanly to debug signing.
3. Build release APK via Gradle:
   ```powershell
   gradle :app:assembleRelease
   ```
4. APK output: `app/build/outputs/apk/release/app-release.apk`. (GitHub Actions CI in `.github/workflows/ci.yml` validates `:app:assembleDebug` and `:app:lintDebug` on every push.)

---

## Companion Windows Host

- Windows Desktop Repository: **[github.com/lithooo/Nens](https://github.com/lithooo/Nens)**
