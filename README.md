[![OpenGenesis 0.8.1 Home and Efficiency with sample data](docs/media/0.8.1/hero.jpg)](docs/gallery.md)



# OpenGenesis

OpenGenesis is an open-source Android companion for Genesis vehicles. Check range and lock status, warm the cabin, or adjust charging limits from your phone. The connected app talks directly to Genesis Connected Services without a Home Assistant server.

[**Download OpenGenesis 0.8.1 for Android**](https://github.com/MentallyQuill/OpenGenesis/releases/download/v0.8.1/OpenGenesis-0.8.1.apk) · [Installation guide](docs/install.md) · [Release notes and checksum](docs/0.8.1.md)

Requires Android 8 or newer, a 64-bit ARM or x86_64 device and an enrolled US account. You can also [build the offline demo](docs/build.md) with sample vehicles.

Version 0.8.1 adds per-vehicle efficiency charts, editable readings and a choice of measurement units. You can check GitHub for stable updates from the app. To test upcoming changes, see [Preview builds](PREVIEW.md).

[Interface preview](#interface-preview) · [Supported vehicles](#supported-vehicles) · [0.9.0 user manual](docs/guide.md) · [0.8.1 quick start PDF](docs/user-manual/OpenGenesis-Quick-Start-0.8.1.pdf) · [Installation](docs/install.md) · [Releases](https://github.com/MentallyQuill/OpenGenesis/releases) · [FAQ](docs/faq.md)

## Supported vehicles

OpenGenesis requires active US Genesis Connected Services. Untested models are candidates for owner testing. [Compatibility details](docs/compatibility.md) · [Test your vehicle and report results](docs/vehicle-testing.md)

| Genesis model | US model years | Status |
| --- | --- | --- |
| Electrified GV70 | 2023–2025 | **Tested (2025)** |
| Electrified GV70 | 2026+ | Untested |
| GV70 | 2022–2025 | Untested |
| GV70 | 2026+ | Untested |
| GV60 | 2023–2025 | Untested |
| GV60 | 2026+ | Untested |
| GV80 | 2021–2024 | Untested |
| GV80 | 2025+ | Untested |
| GV80 Coupe | 2025+ | Untested |
| G70 | 2019–2021 | Untested |
| G70 | 2022+ | Untested |
| G80 | 2017–2020 | Untested |
| G80 | 2021–2024 | Untested |
| G80 | 2025+ | Untested |
| Electrified G80 | 2023–2024 | Untested |
| G90 | 2017–2019 | Untested |
| G90 | 2020–2022 | Untested |
| G90 | 2023+ | Untested |

## What OpenGenesis does

| Task | Screen or control |
| --- | --- |
| Check the car before leaving | **Home** shows vehicle status, battery, and range along with when the report was recorded. |
| Set cabin temperature | Use **Climate** to set a temperature, save presets or extend the run time. The countdown starts when the vehicle confirms. |
| Set charge limits | On supported EVs, **Charging** lets you set separate AC and DC limits. Trip Boost temporarily sets the target to 100%. |
| Check vehicle readings | **Vehicle Status** shows available tire pressures, open doors and windows, 12 V battery level and fluid warnings. |
| Find your parking spot | **Location** points a live compass toward your car. Authenticate again to open the pin in Maps. |
| Assign a widget to a vehicle | In **Garage**, choose which vehicle a 2×1, 2×2 or 4×2 widget follows. |
| Customize the dashboard | Choose a vehicle silhouette and paint, adjust the accent and button finish, and arrange up to five **Home Controls**. |
| Check a command | Open **Activity** for recent results or **Telemetry** for the vehicle report. |
| Get a reminder | Enable Walk-Away, 12V or Evening Plug-In alerts individually in **Settings**. |

Available controls depend on your vehicle, enrollment, and phone. [Walk through the controls](docs/guide.md) or [review privacy and permissions](docs/privacy.md).

## Interface preview

[Browse all 31 screen views](docs/gallery.md) for sign-in, vehicle selection, remote controls, reports, settings and widgets. The images use sample data. Available controls depend on the vehicle and account.

| [Climate presets](docs/gallery.md#climate-presets) | [Charging limits](docs/gallery.md#charging-limits) |
| --- | --- |
| ![Climate and saved presets](docs/media/0.8.1/climate.jpg) | ![AC and DC limits and the confirmation screen](docs/media/0.8.1/charging.jpg) |
| [Efficiency history](docs/gallery.md#efficiency-history) | [Android widgets](docs/gallery.md#android-widgets) |
| ![Chart and reading editor](docs/media/0.8.1/efficiency.jpg) | ![Vehicle selection and three widget sizes](docs/media/0.8.1/widgets.jpg) |

## Building from source

The default build includes the Kotlin core and offline Android demo. The connected owner build is opt-in.

1. Follow the [build guide](docs/build.md) using Android Studio, Codex, Claude Code, or Antigravity.
2. Follow the [installation guide](docs/install.md) to install on Android 8 or newer, or run in an emulator.
3. For connected build architecture and security requirements, read the [connected build notes](docs/build.md#connected-owner-build) and [security guidance](SECURITY.md).

<details>
<summary>Build commands and a prompt for Codex, Claude Code, or Antigravity</summary>

With JDK 17 and Android SDK 35 installed, open the repository root and run `./gradlew :core:test :app:assembleDebug :app:lintDebug` (or `.\gradlew.bat` in PowerShell). The debug APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

Or paste this into your coding assistant:

> Follow docs/build.md to build the repository locally, run tests and lint, and show me the APK path and SHA-256. Keep source files and build verification unchanged. Do not install or publish anything.

The [connected owner build](docs/build.md#connected-owner-build) requires the `-Powner` flag, Python 3.14 and a pinned community adapter.

</details>

## Architecture

Kotlin and Jetpack Compose power the Android UI. The connected owner module embeds a pinned Python community adapter directly on the phone via Chaquopy to communicate with US Genesis Connected Services — no Home Assistant server or external login broker required.

| Directory | What lives there |
| --- | --- |
| [app](app) | Offline Android harness without internet permission |
| [core](core) | Shared vehicle models, report freshness, and unit tests |
| [docs](docs) | Build guides, vehicle compatibility, design docs, and release checklists |
| `owner` *(pre-release)* | Connected dashboard, biometric auth, widgets, and background scheduling |
| `tools/community` *(pre-release)* | Adapter checksums, pinned Python dependencies, and contract tests |

[Contributing](CONTRIBUTING.md) · [Design](docs/design/README.md) · [Development plan](docs/development-plan.md) · [Research](docs/research.md) · [Changelog](CHANGELOG.md) · [Release process](docs/releases.md)

OpenGenesis is an independent open-source project and is unaffiliated with Genesis Motor America or Hyundai Motor Group. Original OpenGenesis code and documentation are licensed under the [GNU Affero General Public License, version 3 only](LICENSE) (AGPL-3.0-only); [third-party notices](THIRD_PARTY.md) cover separate components.
