<div align="center">

<picture>
  <source media="(prefers-color-scheme: light)" srcset="assets/bloom-banner-light.svg">
  <img src="assets/bloom-banner.svg" alt="Bloom — Discord Rich Presence for Android" width="100%">
</picture>

<br>

**Discord Rich Presence for Android, built with Material 3 Expressive.**

Android 8+ (`arm64-v8a`) · Pure Kotlin · Direct Discord AIDL RPC

[Releases](https://github.com/frmewtwo/bloom/releases) · [Source](https://github.com/frmewtwo/bloom) · [Issues](https://github.com/frmewtwo/bloom/issues)

</div>

## What Bloom Does

- **Expressive design** — Jetpack Compose with Material 3 Expressive, Soft Botanical palettes, Dynamic Material You, and AMOLED dark mode.
- **Media & Apps modes** — Automatic detection via `MediaSessionManager` / `NotificationListenerService` and `UsageStatsManager`, with optional Accessibility boost for faster switching.
- **Custom RPC Studio** — Custom verb, status display mode, timestamps, artwork URLs or uploads, up to two buttons, and saved Room presets.
- **Per-app overrides** — Custom names, templates (`{app}`, `{title}`, `{artist}`, `{album}`), verbs, artwork URLs, and hide toggles for installed apps.
- **Direct AIDL IPC** — Talks to Discord directly over `IDiscordRpcService` with no user tokens or self-bot Gateway.

## Quick Setup

1. Install the latest APK from [Releases](https://github.com/frmewtwo/bloom/releases).
2. Follow the 3-step onboarding (or open **Settings → Background Operation**) to grant **Notification Access** (Media mode) and **Usage Access** (Apps mode).
3. *(Optional)* Enable **Accessibility Service** for faster app switching. On sideloaded APKs, open **App Info → ⋮ → Allow restricted settings** first.
4. Pick **Media**, **Apps**, or **Custom** on the home screen.

> **Xiaomi / Redmi / POCO (HyperOS / MIUI):** An in-app checklist appears automatically in onboarding and Settings on these devices — enable **Background Autostart**, set **Battery Saver → No restrictions**, lock Bloom in Recents, and disable **Pause app activity if unused**.

## Privacy & Architecture

- Detection runs locally on-device with no analytics, ads, or Discord user tokens.
- Artwork lookup checks iTunes and Deezer first; optional video thumbnail / local cover art uploads relay through `bloom-api` with a 24-hour TTL (configurable or toggleable in Settings).
- Built in pure Kotlin using Jetpack Compose, Material 3 Expressive, Room, DataStore Preferences, OkHttp, Coil, and Discord's AIDL RPC interface (`app/src/main/aidl/com/discord/socialsdk/rpc/`).

```text
app/src/main/
├── aidl/com/discord/socialsdk/rpc/   # AIDL IPC interfaces
├── res/                              # Brand vectors, splash morph, adaptive icons
└── kotlin/com/frmewtwo/bloom/
    ├── artwork/                      # L1/L2/L3 artwork pipeline & resolvers
    ├── brand/                        # Animated BloomMark vector
    ├── data/                         # bloom-api client, Room DB, DataStore prefs
    ├── discord/                      # IPC protocol, transport, dispatcher
    ├── engine/                       # Foreground service, detectors, arbitrator
    ├── ui/                           # Theme, onboarding, home, apps, custom, settings
    └── util/                         # DeviceInfo (HyperOS/MIUI gate & diagnostics)
```

## Build from Source

Requires JDK 17+ and Android SDK (`compileSdk 36`, `targetSdk 36`, `minSdk 26`).

```bash
# Run unit tests
./gradlew test

# Build debug APK
./gradlew assembleDebug

# Build minified arm64-v8a release APK (unsigned unless signing env vars are set)
./gradlew assembleRelease
```

Release signing in `app/build.gradle.kts` reads `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` when present. Tagged releases (`v*`) are built and published via `.github/workflows/release.yml` using the `production-release` GitHub environment.

## License

Licensed under the [GNU General Public License v3.0 (GPL-3.0)](LICENSE).
