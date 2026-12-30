# Aegis

A console-style quick overlay and dual-thumb controller shortcut utility for Android handhelds (Android 12+).

<p align="center">
  <img src="docs/media/aegis-demo.gif" alt="Aegis Dual-Screen Overlay Demo" width="520" />
</p>

> **A quick note on how this started:** Aegis was never originally meant to be published. I built it purely for myself to make my own handheld feel more like a modern home console without relying on Shizuku or ADB. After using it every day, I figured others might enjoy it too — so **v1.0.0** is an initial public release to see if the project clicks with the community and to gather feedback, bug reports, and requests for other devices and frontends.

> **Transparency — 100% AI-built:** This application was written **100% by AI** under my direction and tested on my own hardware. Please take that for what it implies: the codebase may contain rough edges, unconventional architecture, or subtle bugs — especially on devices, firmwares, or Android versions I haven't been able to test. Use it at your own discretion, feel free to review the source code, and bug reports or PRs from human developers are very welcome.

> **Visual inspiration:** The overlay's aesthetic, glass-like beveled surfaces, and overall console layout are heavily inspired by **Cocoon**. Aegis contains no proprietary assets or code from Cocoon — default UI sounds are synthesized procedurally at runtime.

---

## Features

- **Console-style quick overlay**
  - Opens with **Home** (single press, double press, or long press) and is fully navigable by controller (D-Pad, analog stick with console-style two-stage repeat, touch).
  - **Dual-screen mode** (game showcase on top, full touch & controller hub on bottom) and **automatic single-screen adaptation** (hides dual-screen controls, swap/focus actions, bottom display sliders, and unavailable hardware toggles such as 120 Hz or joystick LEDs).
- **Zero-Shizuku / Zero-ADB native operation**
  - On supported AYN / Retroid firmwares, hardware controls, true app closing (`force-stop`), task management, display swapping, and display focus switching work natively — no Developer Mode, no ADB, and no Shizuku required. That means anti-cheat games (like Fortnite) work happily alongside Aegis.
- **Zero-leak global in-game shortcuts**
  - Hold **Home** (left thumb) or **Back** (right thumb) + any trigger/button to adjust volume or brightness, take screenshots, swap displays, toggle display focus, open Android Recents, control music, or return home / quit per screen without leaking inputs to the active game.
  - Every shortcut is **optional and customizable**, with a **per-app ignored list** (e.g., Moonlight, Chiaki, or emulators with custom hotkeys).
- **Universal Music Player**
  - Auto-discovers installed `MediaLibraryService` / `MediaBrowserService` players (e.g., Square, Spotify, YouTube Music, Poweramp, Symfonium, Musicolet, VLC) with full playlist/library/queue browsing when supported.
  - Falls back seamlessly to Android's **active `MediaSession`** (play/pause, skip, seek, live progress, artwork) for any music app — plus a zero-permission media-key fallback.
  - Displays a compact **2/3 game showcase + 1/3 music card** split on the Now Playing tab when a track is active.
- **Per-display quick settings & Task Manager**
  - Independent or synced brightness & volume sliders (click-to-edit so controller navigation never drifts), Night Mode, Haptics, and 120 Hz / joystick LED controls where supported.
  - Live task manager with RAM readout, focus/move-to-other-screen/close actions, and quick access to Android Recents.
- **Themes, Dynamic Accent & Autonomous SFX**
  - 3 theme modes (**Dark**, **True OLED**, **Light**), **11 accent palettes**, and **Dynamic Accent** extraction from the active screen.
  - 15 built-in synthesized console UI sounds (`aegis_default`), plus optional external sound packs placed under `/sdcard/Aegis/sounds/` or `/sdcard/Cocoon/assets/sounds/`.
- **Localization**
  - Full **English (default)** and **French** translations with automatic system language detection and an in-app language picker (**System / English / Français**).
- **First-run setup guide & Nintendo/Xbox layout toggle**
  - 4-step controller-navigable walkthrough covering permissions (including battery exemption), shortcut cheat sheet, **all** themes/accents, and **A/B swap**.

---

## Device & Frontend Compatibility (v1.1.0)

| Capability | AYN (Thor / Odin 2*) & Retroid* | Other Android 12+ Devices |
| :--- | :---: | :---: |
| Overlay, brightness, volume, screenshots, music, themes, SFX | Yes | Yes |
| Hardware Home interception & zero-leak Home/Back chords | Yes (`com.odin.mapping` / `com.rp.mapping`) | Limited by Android OS (Accessibility fallback) |
| True force-stop, task manager, swap & focus display | Yes (via `PServerBinder`, no Shizuku/ADB) | Not available without privileged backend |
| Dual-screen hub / swap / focus | Auto-enabled when 2 displays are present | Auto-hidden on single-screen devices |

*\*Exact firmware capabilities vary by model.*

- **Multi-Frontend Support (Cocoon, ES-DE, iiSU & Standalone Android)**
  - Choose your frontend (**Cocoon**, **ES-DE**, **iiSU**, or **None**) and pick its folder on internal storage or microSD card inside **Aegis → General**.
  - **Cocoon**: full hero/logo/icon media, launch logs, shortcut disambiguation, and playtime tracking.
  - **ES-DE**: reads `downloaded_media/<system>/{fanart,miximages,marquees,covers}` and `gamelists/<system>/gamelist.xml` recents & playtimes.
  - **iiSU**: reads `assets/media/roms/...` and `assets/media/android/apps/...` (`hero_*`, `slide_*`, `title`, `icon`).
  - **Standalone Android (`None`)**: no external frontend folder required.
- **Modular Overlay & Universal-First Music Engine**
  - Toggle the **Overlay / Dock** off for pure zero-leak shortcuts-only mode, or hide **Music**, **Shortcuts**, and **Task Manager** tabs individually.
  - **Universal-first Music Engine**: reactive `MediaSession` listening works immediately with Spotify, YouTube Music, Apple Music, Deezer, Tidal, VLC, Poweramp, and Square — with full `MediaBrowser` library & queue browsing enabled automatically for open players.
- **Deep Look & Feel Personalization**
  - 3 theme modes (**Dark**, **True OLED**, **Light**), distinct spectrum **glossy accent orbs** + **3 monochromes**, **Dynamic Accent**, and **Custom HSB + Hex (`#RRGGBB`)** color picker.
  - **Glass / Solid** surface material, **Blur / Dimming / Rim highlight**, **Focus cursor style** (*Static / Animated / Glow*) & **thickness**, **Panel corners** (*Compact / Standard / Rounded*), **Overlay backdrop** (*Live Blur / Game Hero / OLED Black*), **Animation speed**, **24h/12h clock**, optional controller legend, and **Theme Preset sharing** (`AEGIS-1:...`).

---

## Installation

1. Download `Aegis-v1.1.0-release.apk` from the **Releases** page (compatible with **Obtainium**).
2. Install the APK on your Android 12+ handheld (`minSdk 31`, `targetSdk 34`).
3. Launch **Aegis** and follow the 4-step setup guide to grant each permission **manually one by one** through official Android settings (Aegis never grants permissions behind your back):
   - **Required for core overlay:** Accessibility, Display over other apps (Overlay), Usage access (active game & playtime).
   - **Optional:** Modify system settings (brightness sliders), All files access + **Cocoon Folder** (required if you want ROM banners/logos & emulated recents), Battery exemption, and Media Access (universal music dock).

> **Note on `PServerBinder` (AYN / Retroid):** Aegis never uses vendor services to silently grant permissions. On supported firmwares, `PServerBinder` is used strictly for hardware/window actions that Android blocks for normal apps (display focus switching, screen swapping, true `force-stop`, and hardware brightness fallback).

> **Note on the Media Access permission:** Aegis registers a minimal passive `NotificationListenerService` solely so Android's `MediaSessionManager.getActiveSessions()` exposes the currently playing track and artwork. Aegis does **not** read, log, or store any notifications.

---

## Building from Source

### Prerequisites
- JDK 17
- Android SDK (API 34)

### Build Debug / Run Tests
```bash
./gradlew testDebugUnitTest assembleDebug
```

### Build Signed Release APK
1. Copy `keystore.properties.example` to `keystore.properties` (gitignored):
   ```properties
   storeFile=aegis-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=aegis
   keyPassword=YOUR_KEY_PASSWORD
   ```
   *(Alternatively, set `AEGIS_KEYSTORE_FILE`, `AEGIS_KEYSTORE_PASSWORD`, `AEGIS_KEY_ALIAS`, and `AEGIS_KEY_PASSWORD` as environment variables.)*
2. Run:
   ```bash
   ./gradlew assembleRelease
   ```
   The signed, R8-shrunk APK is written to `app/build/outputs/apk/release/Aegis-v1.1.0-release.apk`.

---

## Feedback & Roadmap

Since this is a v1.0 shared from a personal project, **issues and feedback are especially welcome**:
- Which handheld & Android version are you using?
- Which frontend would you like supported next (ES-DE, RetroArch, Daijishō, Beacon, iiSU…)?
- Any bugs, rough edges, or translation improvements?

Possible next steps depending on community interest:
- Multi-frontend provider architecture (`ES-DE`, `RetroArch`, etc.)
- Optional Shizuku backend for non-AYN devices that want true task management / force-stop
- Additional languages (ES, DE, JA, …)
- Export / import configuration backup

---

## License & Notices

- Licensed under the **MIT License** — see [LICENSE](LICENSE).
- Third-party font, library, and design inspiration notices — see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
