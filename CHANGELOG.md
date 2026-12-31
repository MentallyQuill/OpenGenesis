# Changelog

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
