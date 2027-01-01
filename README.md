<div align="center">

# bloom.

**Pixel-native Discord Rich Presence for Android.**  
Pure Kotlin · Jetpack Compose · Material 3 Expressive · Official Discord Social SDK

<p>
  <img src="https://img.shields.io/badge/Android-8.0%2B_(API_26%E2%80%9336)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android API 26-36" />
  <img src="https://img.shields.io/badge/Kotlin-2.1.10-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.1.10" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-Material_3_Expressive-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Material 3 Expressive" />
  <img src="https://img.shields.io/badge/Discord_Social_SDK-1.11.25943-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord Social SDK" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-1E2024?style=for-the-badge&logo=arm&logoColor=white" alt="ARM64" />
  <img src="https://img.shields.io/badge/Page_Size-16_KiB_Aligned-3B5A86?style=for-the-badge" alt="16 KiB Page Size" />
</p>

<p>
  <img src="https://img.shields.io/badge/Design-Dynamic_Material_You-6750A4?style=flat-square&logo=materialdesign&logoColor=white" alt="Material You" />
  <img src="https://img.shields.io/badge/Themes-Dynamic_%7C_Dark_%7C_AMOLED_%7C_Light-26292E?style=flat-square" alt="Themes" />
  <img src="https://img.shields.io/badge/Motion-120_Hz_MotionScheme.expressive()-3D6652?style=flat-square" alt="120 Hz Expressive Motion" />
  <img src="https://img.shields.io/badge/Privacy-No_User_Tokens-23362D?style=flat-square&logo=shield&logoColor=white" alt="No User Tokens" />
  <img src="https://img.shields.io/badge/Artwork-bloom--api_Edge_Worker-F38020?style=flat-square&logo=cloudflareworkers&logoColor=white" alt="Cloudflare Workers" />
</p>

</div>

---

## Overview

**Bloom** (`com.frmewtwo.bloom`) is a clean-slate Android Discord Rich Presence app built in pure Kotlin and Jetpack Compose with **Material 3 Expressive** motion and theming. It wraps the official **Discord Social SDK (`1.11.25943`)** through a thin, 16 KiB-aligned C++ JNI bridge—no Rust toolchain, no `cargo-ndk`, no UniFFI, and **no user tokens / self-bot Gateway**.

---

## Features

- **Pixel-Native Material 3 Expressive UI**
  - **4 Theme Modes:** Dynamic Material You (default on Android 12+), Neutral Graphite Dark, Pure AMOLED Black, and Alabaster Light.
  - **Refined Header:** Animated morphing `BloomMark` (`28 dp`) beside the lowercase `bloom.` wordmark and a tonal status pill (`Live`, `Connecting`, `Paused`, `Idle`).
  - **120 Hz Motion:** `MotionScheme.expressive()` springs, smooth `BloomMark` state morphing (settles statically), `AnimatedContent` transitions, haptic press corner morphing, and `ANIMATOR_DURATION_SCALE` reduced-motion support.
  - **Slim Floating Navigation:** `Home`, `Apps`, and `Settings` on `surfaceContainerHigh`.

- **Hybrid App & Media Detection**
  - Runs inside a `FOREGROUND_SERVICE_SPECIAL_USE` service (never `dataSync` or `mediaPlayback`) with in-place notification updates.
  - **Usage Access primary detector** (`UsageStatsManager.queryEvents()` with 60 s lookback, configurable 500–3000 ms polling).
  - **Optional Accessibility boost** (`TYPE_WINDOW_STATE_CHANGED` / `TYPE_WINDOWS_CHANGED`, `TYPE_APPLICATION` + `isFocused`, PiP area tie-break) for `<100 ms` switching.
  - **Universal Media Detection:** `MediaSessionManager` + `NotificationListenerService` fallback (`MediaStyle` / `EXTRA_MEDIA_SESSION` / `getLargeIcon()`), multi-session arbitration (`playing` > `buffering` > newest update), 45 s zombie-session watchdog, and Unix-second timestamp extrapolation.
  - Dynamic filtering of `SystemUI`, `PermissionController`, active IMEs, and launchers with configurable grace hold.

- **Official Discord Social SDK Bridge (`libbloom_discord_bridge.so`)**
  - **Direct RPC (default, no login):** Initializes `discordpp::Client` with `SetApplicationId` without gating on OAuth `Status::Ready`.
  - **Optional PKCE OAuth2:** Full `CreateAuthorizationCodeVerifier` → `Authorize` → `GetToken` → `UpdateToken` → `Connect()` flow with `RefreshToken` and `RevokeToken` sign-out.
  - **Deadlock-safe threading:** Separate `g_sdk_mutex` and `g_state_mutex` so synchronous SDK callbacks inside `RunCallbacks()` (`45 ms` pump) can never self-deadlock.
  - **Rate-limited conflation dispatcher:** Single-slot latest-wins queue capped at 4 updates / 20 s with a 5 s call timeout.
  - **Clean teardown:** Unconditional `ClearRichPresence()` → `10 × 40 ms` `RunCallbacks()` flush → `Disconnect()` + `reset()`.

- **Zero-Flicker 3-Tier Artwork (`bloom-api`)**
  - L1 `LruCache` → L2 Room cache (`24 h` TTL) → single-flight `bloom-api` edge resolution (`GET /icon/{pkg}`, `POST /upload`, `GET /health` — never `HEAD`).
  - Optional 256×256 `WEBP_LOSSY` q78 upload for sideloaded icons and local media bitmaps (**OFF by default**).
  - Strict `https://` + `≤ 128`-char URL guard; omits `ActivityAssets` entirely when no verified URL exists to avoid broken `?` icons on Discord.

- **Kizzy & PreMiD-Style Customization**
  - **Custom RPC Studio:** `Playing`, `Listening`, `Watching`, `Competing`; `StatusDisplayTypes`; live 128-char counters; artwork URLs or gallery→WebP upload; tooltips; `Elapsed`/`Custom`/`Off` timestamps; up to **2 clickable buttons**; and Room DB presets.
  - **Per-App Bottom Sheet:** Custom `Name`/`Details`/`State` with template variables (`{app}`, `{title}`, `{artist}`, `{album}`), verb/display overrides, custom image URLs, and hide/exclude toggle.
  - **Global Formatting Toggles:** Default `StatusDisplayType`, elapsed timers, media progress bar, app badge on media, paused media timeout, media-over-apps priority, and pause on screen off.
  - **Diagnostics:** SDK mode & status, exact `ClientResult`, active detector, `MediaSession` count, `lg`/`sm` lengths, `bloom-api` status, last teardown reason, and 1-tap copy.

---

## Architecture

```text
app/
├── libs/discord_partner_sdk.aar          # Discord Social SDK 1.11.25943
└── src/
    ├── main/
    │   ├── cpp/
    │   │   ├── CMakeLists.txt            # 16 KiB aligned (-Wl,-z,max-page-size=16384)
    │   │   └── bloom_discord_bridge.cpp  # Thin C++ JNI bridge (dual-mutex deadlock-safe)
    │   ├── res/                          # Adaptive icons & 630 ms splash vector morph
    │   └── kotlin/com/frmewtwo/bloom/
    │       ├── brand/                    # BloomMark.kt morphing vector composable
    │       ├── discord/                  # DiscordBridge, PresenceDispatcher, guards
    │       ├── engine/                   # BloomService, AppDetector, MediaArbitrator, NLS, A11y
    │       ├── artwork/                  # ArtworkPipeline (L1/L2/L3), BitmapProcessor
    │       ├── data/                     # BloomApiClient, BloomDatabase (Room), BloomPreferences
    │       └── ui/                       # theme, components, home, apps, custom, settings
    └── test/kotlin/com/frmewtwo/bloom/   # Unit tests
```

---

## Build & Test

**Requirements:** JDK 17+, Android SDK (`compileSdk 36`, `build-tools 35.0.0`), NDK `27.2.12479018`, CMake `3.22.1`.

```bash
# Run unit tests
./gradlew testDebugUnitTest --no-daemon

# Build minified arm64-v8a release APK (16 KiB aligned)
./gradlew assembleRelease --no-daemon

# Verify 16 KiB page alignment
zipalign -c -P 16 4 app/build/outputs/apk/release/app-release.apk
```

---

## Device Setup (HyperOS / Android 14–16)

1. Open **Settings → Readiness** and grant **Usage Access** and **Notification Access**.
2. *(Optional)* Enable **Accessibility Service** for `<100 ms` switching (on sideloaded APKs: App Info → `⋮` → **Allow restricted settings** first).
3. On HyperOS: enable **Background Autostart**, set **Battery Saver → No restrictions**, lock Bloom in Recents, and disable **Pause app activity if unused**.
4. Tap **Settings → Discord Connection → Send Test** to verify the live `ClientResult` response.

---

## Notes & Privacy

- Fresh installs default to `broadcasting = false` and `uploadLocalBitmaps = false`.
- Discord hides Rich Presence buttons on your own self-view; test button rendering from a second account.
- No user tokens, self-bot Gateway, Rust, or anonymous third-party image hosts are used.
- `app/build/outputs/apk/release/app-release.apk` is signed with the debug keystore until a release signing config is provided.
