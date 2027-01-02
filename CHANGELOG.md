# Changelog

## [0.9.1-alpha.2](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.1-alpha.2) — Android prerelease · Build 24

### Home Rows and vehicle location

- Pin **Locate** and **Navigate** for eligible US Hyundai Bluelink and Kia Connect vehicles. Pin **Efficiency** on any powertrain.
- Check the age of the last known position in Vehicle Health or tap **Refresh GPS**. Navigate asks before using a position that is at least 15 minutes old or has no reliable timestamp.
- Keep newer GPS fixes when an older report arrives. The compass accounts for screen rotation and hides the arrow when the heading or phone position is unreliable.

### Remote controls and Surround View

- Add **Flash Lights** and **Horn & Lights** for eligible Hyundai vehicles. Kia US horn and lights remain disabled pending verification.
- Add Hyundai and Kia **Capture 360°** where the service reports camera support. Select **Full** to save the original image unchanged. Individual angles and grids save as lossless PNG. The previous 6 MB limit has been removed.
- Prevent overlapping charge-limit changes and hide controls for the session when the service explicitly reports that a feature is unsupported or unavailable under the subscription.

## [0.9.1-alpha.1](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.1-alpha.1) — Android prerelease · Build 23

- Tap **Edit** above the Home Row to add buttons, drag them between rows, or undo changes before tapping **Done**. Each vehicle keeps its own layout. Rows wrap to fit the screen.
- Pin dedicated Climate Start and Climate Stop buttons, charging controls, or shortcuts such as Locate, Navigate and Capture 360°. Choices depend on the vehicle profile and connected service.
- The editor shows which saved buttons are unavailable on the current vehicle. Existing presets and schedules stay in their own sections.
- Hold a pinned button to reorder it. The shorter hold time makes it easier to move buttons between rows. In both Home Row and Presets, dropping outside the editor cancels the move. Tap the minus button to remove a pin.

## [0.9.0](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0) — Stable Android release · Build 22

[User manual](docs/guide.md) · [Quick start PDF](docs/user-manual/OpenGenesis-Quick-Start-0.9.0.pdf) · [Installation](docs/install.md)

- Set a delayed climate start or schedule weekly, alternating-week and monthly runs. Add or skip individual dates and check the next start before leaving Home.
- Customize each vehicle’s profile, paint and artwork in My Garage. Review your model and trim after upgrading. Hyundai and Kia account support is experimental.
- Browse other screens while a command runs. A second command is never queued. Tap an unconfirmed result or the report timestamp to check live status.
- Choose Smooth, Reduced or Off for transitions and review alert permissions in Settings. Optional afternoon checks notify you of stable updates.
- Android’s recent apps preview can show vehicle details. On Android 13 and later the app hides the preview during sign-in and verification.

## [0.9.0-rc.2](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-rc.2) — Android release candidate

- See the next climate start at a glance. Schedules are sorted by next run, with paused entries last. Set the time with hour, minute and AM/PM wheels.
- Choose Smooth, Reduced or Off for screen transitions in Appearance.
- Review what vehicle alerts cover before granting notification access. Update checks alone no longer trigger the permission prompt.
- Get clearer explanations when Connected Services declines a command, including scheduled climate starts and quick actions.
- Improved garage dialog positioning and vehicle profile editing.
- Android’s recent apps preview can now show vehicle details. On Android 13 and later, the preview is hidden during sign-in and verification.

## [0.9.0-rc.1](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-rc.1) — Android release candidate

- Navigate while a remote command runs. A second command shows the active operation and is never queued. After 15 seconds the dashboard indicates that it is waiting for the vehicle.
- See confirmations across screens and tap an unconfirmed result to request live status. The timestamp also starts a live sync. Reports at least an hour old are marked stale.
- Tap the door status for Vehicle Health or the climate status and countdown for Cabin Climate. Review scheduled start times and estimated end times. Manual climate settings are saved per vehicle.
- Keep browsing saved data offline. Controls recover when the connection returns. Service errors show a short explanation with optional details.
- Return to the previous scroll position, see smoother range and energy changes, and use larger header controls. Removed explicit vibration feedback from app controls.

## [0.9.0-alpha.1](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-alpha.1) — Android preview

- Expanded My Garage with custom vehicle profiles, transparent Hyundai and Kia artwork, and custom paint. Fixed profile persistence, trim lookup, vehicle switching and GV70 artwork caching.
- Added delayed starts to Cabin Climate. The timer saves the selected settings independently of the runtime.
- Added optional afternoon checks for stable releases, a Settings indicator and silent update notifications. Both automatic checks and notifications default to on.

## [0.8.2-alpha.1](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.8.2-alpha.1) — Preview

- Choose a vehicle by VIN ending and save its model, year, paint and optional nickname in My Garage. Incomplete profiles use a neutral garage icon on the dashboard and widgets.

## [0.8.1](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.8.1) — 2026-12-30

- Deleting a climate preset disables schedules that used it. Select another preset before turning those schedules back on. Queued alarms check the current schedule before starting climate control.

- Added per-vehicle efficiency history, editable data points and adjustable battery or fuel capacity.
- Added US, Canadian, European and custom measurement preferences.
- Added manual GitHub release checks with browser downloads. Unreadable responses and missing releases are reported separately from a successful version check.
- Restored the selected vehicle's capacity when switching cached dashboards and cleared saved efficiency history on sign-out.
- Changed the project license to AGPL-3.0-only for this version. Third-party notices remain in effect.

## 0.8.0

- Introduced the production signing certificate for connected Android builds.
- Preserved widget readings when a report omits fields and distinguished interrupted confirmation from vehicle rejection.
- Moved background vehicle requests into Android jobs and protected recent-app previews on Android 13 and newer.

## Earlier builds

### 0.7.3-owner preview

- Paired the OpenGenesis wordmark with illuminated vehicle silhouettes and added paint and nickname choices in Garage.
- Added appearance controls, customizable Home shortcuts, preset editing and widget assignments.
- Documented Surround View availability, command history, telemetry and reminder settings in the [owner guide](docs/guide.md).
- Refreshed the [interface gallery](README.md#interface-preview) with V097 sample screens and variations of the original obsidian artwork.
- Included project and community adapter notices in owner assets.

## 0.6.0-owner · Private Android preview

- Added vehicle-specific controls, charge targets, Trip Boost and confirmed climate countdowns.
- Added tire and opening reports, location guidance, reminders and home-screen widgets.
- Restricted sensitive actions by device authentication and vehicle capability.

See [preview details](docs/owner-trial.md) and [migration guidance](SECURITY.md#signing-and-verifying-an-owner-release). V097 is a separate design preview.
