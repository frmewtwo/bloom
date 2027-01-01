<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/bloom-banner.svg">
  <img src="assets/bloom-banner-light.svg" alt="Bloom — Discord Rich Presence for Android" width="100%">
</picture>

<br>

**Let your Discord presence reflect what you're doing.**

A native Android Rich Presence client, built with Material 3 Expressive.

<br>

<a href="https://github.com/frmewtwo/bloom/releases/latest"><img src="assets/readme/download.svg" width="31%" alt="Download APK"></a>
<a href="https://github.com/frmewtwo/bloom/tree/main/app"><img src="assets/readme/source.svg" width="31%" alt="Source code"></a>
<a href="https://github.com/frmewtwo/bloom/issues"><img src="assets/readme/issues.svg" width="31%" alt="Report an issue"></a>

<br><br>

<a href="https://developer.android.com/"><img src="assets/readme/android.svg" alt="Android 8.0+" height="28"></a>
<a href="https://kotlinlang.org/"><img src="assets/readme/kotlin.svg" alt="Kotlin" height="28"></a>
<a href="https://m3.material.io/"><img src="assets/readme/m3e.svg" alt="Material 3 Expressive" height="28"></a>
<br>
<a href="#under-the-hood"><img src="assets/readme/rpc.svg" alt="Direct AIDL RPC" height="28"></a>
<a href="LICENSE"><img src="assets/readme/licencegplv3.svg" alt="GPL-3.0" height="28"></a>

<br>

[Features](#experience) · [Getting started](#getting-started) · [Privacy](#privacy--permissions) · [Build](#build-from-source)

<sub>Android 8.0+ · ARM64 · Open source</sub>

</div>

<p align="center"><img src="assets/readme/divider.svg" width="100%" alt=""></p>

## <img src="assets/readme/flower.svg" width="23" height="23" align="top" alt=""> Experience

Bloom brings automatic media and app activity to your Discord profile, alongside a studio for creating your own Rich Presence. Switch between modes from one interface, with expressive shapes, Soft Botanical palettes, Material You dynamic colors and an AMOLED theme.

<table width="100%">
  <tr>
    <td width="50%" valign="top">
      <h3><img src="assets/readme/spark.svg" width="19" height="19" alt=""> Media</h3>
      Share what you're listening to or watching. Bloom reads Android media sessions and notifications to discover titles, artists and artwork when available.
    </td>
    <td width="50%" valign="top">
      <h3><img src="assets/readme/clover.svg" width="19" height="19" alt=""> Apps</h3>
      Show the app you're using through Android Usage Access. Optional Accessibility support can make app switching more responsive.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3><img src="assets/readme/flower.svg" width="19" height="19" alt=""> Custom Studio</h3>
      Create your own activity with custom verbs, status display modes, timestamps, artwork and up to two buttons. Save your favorite presets locally.
    </td>
    <td width="50%" valign="top">
      <h3><img src="assets/readme/spark.svg" width="19" height="19" alt=""> Per-app controls</h3>
      Customize app names, activity templates, verbs and artwork, or hide individual apps from your presence.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3><img src="assets/readme/clover.svg" width="19" height="19" alt=""> Made for Android</h3>
      Native Jetpack Compose UI with Material 3 Expressive, Soft Botanical colors, dynamic theming and true-black AMOLED mode.
    </td>
    <td width="50%" valign="top">
      <h3><img src="assets/readme/flower.svg" width="19" height="19" alt=""> Direct Discord RPC</h3>
      Communicates with Discord's Android app over AIDL IPC, without requesting a Discord user token or using a self-bot Gateway connection.
    </td>
  </tr>
</table>

<p align="center"><img src="assets/readme/divider.svg" width="100%" alt=""></p>

## <img src="assets/readme/spark.svg" width="23" height="23" align="top" alt=""> Getting started

1. Download and install the [latest APK](https://github.com/frmewtwo/bloom/releases/latest).
2. Make sure the Discord Android app is installed and signed in.
3. Follow Bloom's onboarding, or open **Settings → Background Operation**. Enable Notification Access for Media mode and Usage Access for Apps mode.
4. Choose **Media**, **Apps** or **Custom** from the home screen.

Accessibility is optional. If Android blocks it for a sideloaded APK, open Bloom's **App info → ⋮ → Allow restricted settings** (where available), then enable the service.

<details>
<summary><b>Using Xiaomi, Redmi or POCO?</b></summary>

HyperOS and MIUI can stop background services. Bloom includes a device-specific checklist during onboarding and in Settings. Enable Background Autostart, set Battery Saver to **No restrictions**, lock Bloom in Recents and disable **Pause app activity if unused**, where these options are available.

</details>

<p align="center"><img src="assets/readme/divider.svg" width="100%" alt=""></p>

## <img src="assets/readme/clover.svg" width="23" height="23" align="top" alt=""> Privacy & permissions

Activity detection runs on your device. Bloom does not include ads, analytics or Discord user-token authentication. Activity you choose to publish is sent to Discord.

Artwork is looked up through iTunes and Deezer first. Optional video thumbnail and local cover-art uploads use [bloom-api](https://github.com/frmewtwo/bloom-api), with a default 24-hour retention period. Artwork relay settings can be configured or disabled in the app. External artwork services receive the requests needed to resolve artwork.

| Access | Purpose |
| :--- | :--- |
| Notification Access | Read media session and notification information for Media mode. |
| Usage Access | Identify the foreground app for Apps mode. |
| Accessibility (optional) | Faster detection of app changes. |
| Notifications & foreground service | Keep presence active while Bloom runs in the background. |
| Installed app visibility | Discover installed apps and support per-app overrides. |
| Internet | Resolve artwork and use the optional artwork relay. |

<p align="center"><img src="assets/readme/divider.svg" width="100%" alt=""></p>

## <img src="assets/readme/flower.svg" width="23" height="23" align="top" alt=""> Under the hood

Bloom is built in Kotlin with a native Compose interface and direct Android IPC to Discord. Its detection engine, artwork pipeline and local storage are separated from the UI.

| Layer | Implementation |
| :--- | :--- |
| Interface | Kotlin · Jetpack Compose · Material 3 Expressive |
| Detection | MediaSessionManager · NotificationListenerService · UsageStatsManager |
| Discord | `IDiscordRpcService` · AIDL IPC |
| Storage | Room · DataStore Preferences |
| Artwork & networking | Coil · OkHttp · bloom-api |
| Android | minSdk 26 · compileSdk / targetSdk 36 · arm64-v8a |

<details>
<summary><b>Project structure</b></summary>

```text
app/src/main/
├── aidl/com/discord/socialsdk/rpc/   # Discord IPC interfaces
├── res/                             # Brand vectors and adaptive icons
└── kotlin/com/frmewtwo/bloom/
    ├── artwork/                     # Artwork pipeline and resolvers
    ├── brand/                       # Animated BloomMark vector
    ├── data/                        # API client, Room and DataStore
    ├── discord/                     # IPC protocol and transport
    ├── engine/                      # Service and activity detectors
    ├── ui/                          # Screens, onboarding and themes
    └── util/                        # Device checks and diagnostics
```

</details>

<p align="center"><img src="assets/readme/divider.svg" width="100%" alt=""></p>

## <img src="assets/readme/spark.svg" width="23" height="23" align="top" alt=""> Build from source

Requires **JDK 17+** and the Android SDK (API 36).

```bash
git clone https://github.com/frmewtwo/bloom.git
cd bloom

./gradlew test
./gradlew assembleDebug
./gradlew assembleRelease
```

The release build enables R8 minification and resource shrinking. APKs are written under `app/build/outputs/apk/`.

<details>
<summary><b>Release signing and automation</b></summary>

Release signing is configured through the following environment variables:

- `ANDROID_KEYSTORE_PATH`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Without signing configuration, the release APK is unsigned. Version tags (`v*`) trigger the [release workflow](.github/workflows/release.yml), which uses the `production-release` GitHub environment. Keep signing credentials outside the repository.

</details>

<p align="center"><img src="assets/readme/divider.svg" width="100%" alt=""></p>

## <img src="assets/readme/clover.svg" width="23" height="23" align="top" alt=""> Contributing & license

Found a bug or have a suggestion? [Open an issue](https://github.com/frmewtwo/bloom/issues). Pull requests are welcome; discuss larger changes first.

Bloom is licensed under the [GNU General Public License v3.0](LICENSE). It is an independent project and is not affiliated with Discord.

<div align="center">

<img src="assets/readme/flower.svg" width="34" height="34" alt="">

**bloom.**

<sub>README inspired by <a href="https://github.com/shreyagarwal72/petal">Petal</a> and <a href="https://github.com/frmewtwo/Native-Anime-Android">still.</a><br>Material badges from Petal and <a href="https://github.com/ziadOUA/m3-Markdown-Badges">m3-Markdown-Badges</a>.</sub>

</div>
