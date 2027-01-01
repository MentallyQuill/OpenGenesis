# OpenGenesis User Manual

**Connected Android app · 0.9.0 · Stable · Build 22**

[Quick start PDF](user-manual/OpenGenesis-Quick-Start-0.9.0.pdf) · [Full PDF](user-manual/OpenGenesis-User-Manual-0.9.0.pdf) · [Offline manual ZIP](user-manual/OpenGenesis-Manual-0.9.0.zip) · [Earlier screen gallery](gallery.md)

For offline use, extract the ZIP and open `index.html` in your browser. The illustrations use sample data.

Use this guide with US Genesis Connected Services, Hyundai Bluelink or Kia Connect. Hyundai and Kia access is experimental. Some illustrations show earlier versions of shared controls.

---

## What do you want to do?

Jump straight to step-by-step instructions for common tasks:

| What you want to do | Go straight to |
| --- | --- |
| Set up a VIN, choose the model year and review equipment | [Set up a vehicle](user-manual/08-garage-and-personalization.md#set-up-a-vehicle) |
| Set a one-time climate delay or cancel it | [Start climate later](user-manual/04-climate.md#start-climate-later) |
| Connect a second account or remove access | [Manage accounts](user-manual/08-garage-and-personalization.md#manage-accounts) |
| Check if your car and Android phone are supported | [Account, vehicle & Android requirements](user-manual/01-getting-started.md#what-you-need-before-installing) |
| Download, verify, install, or upgrade the APK | [Downloading, installing & upgrading](user-manual/01-getting-started.md#downloading-and-verifying-the-apk) |
| Sign in for the first time & enable saved biometric access | [First sign-in & Save Login vs. Use Biometrics](user-manual/02-first-sign-in.md#save-login-versus-use-biometrics) |
| Check when a lock reading was recorded and refresh it live | [Refreshing vehicle status](user-manual/03-home-and-everyday-controls.md#refreshing-vehicle-status) |
| Lock or unlock doors and understand timeouts | [Locking, unlocking & command outcomes](user-manual/03-home-and-everyday-controls.md#locking-and-unlocking-doors) |
| Warm or cool the cabin, save presets, or extend by `+10m` | [Cabin Climate, presets & +10m extensions](user-manual/04-climate.md#configuring-and-starting-cabin-climate) |
| Change AC / DC charge limits, start charging, or use Trip Boost | [Charging limits & Trip Boost · 100%](user-manual/05-charging-and-range.md#viewing-and-changing-ac-and-dc-charge-limits) |
| Track real-world efficiency, calibrate capacity, or fix a bad data point | [Efficiency chart, math & editing points](user-manual/06-efficiency.md#reading-the-chart-time-windows-and-units) |
| Check tire pressures, open windows, 12V battery, compass, or 360° cameras | [Vehicle Status, Location & Surround View](user-manual/07-vehicle-reports-location-and-cameras.md#reading-vehicle-status) |
| Switch vehicles, set nicknames/paint, customize theme, buttons, or units | [Garage, Appearance, Home Controls & Units](user-manual/08-garage-and-personalization.md#switching-and-managing-vehicles-in-garage) |
| Set up Pre-Warm schedules, Walk-Away / Plug-In reminders, or Android widgets | [Schedules, reminders & home-screen widgets](user-manual/09-schedules-reminders-and-widgets.md#setting-up-pre-warm-timers-and-weekly-schedules) |
| Check for updates, lock the app, sign out, or move to a new phone | [Updates, account & safe device transfer](user-manual/10-updates-account-and-privacy.md#locking-signing-out-and-moving-to-a-new-phone) |
| Fix an error message, look up an icon, or file a safe bug report | [Troubleshooting, glossary & icon key](user-manual/11-troubleshooting-and-reference.md#troubleshooting-by-symptom) |

---

## Manual chapters

1. **[Getting Started](user-manual/01-getting-started.md)** — What OpenGenesis does, independent status, supported US vehicles and Android phones, APK verification, installation prompts, upgrading, and first launch.
2. **[First Sign-In](user-manual/02-first-sign-in.md)** — Entering email/password/PIN, **Save Login** vs. **Use Biometrics**, optional permissions, selecting your vehicle, and your first live refresh.
3. **[Home and Everyday Controls](user-manual/03-home-and-everyday-controls.md)** — Reading Home, observation ages (`Cached` vs. `Live`), missing readings, Lock/Unlock, Flash Lights, Horn & Lights, pending/confirmed/rejected/unknown outcomes, cancelling, **Activity**, and **Telemetry**.
4. **[Climate](user-manual/04-climate.md)** — Vehicle capability gating, temperature ruler, defrost/mirrors/wheel/seats, `10 min` vs. `20 min · Extended`, confirmed countdowns, `+10m` extensions, and creating, editing, delaying, and pinning up to 4 presets.
5. **[Charging and Range](user-manual/05-charging-and-range.md)** — Battery %, range, AC/DC mirrored limit gauge (`50%–100%`), starting/stopping charging, and **Trip Boost · 100%** with 6:00 AM automatic restoration.
6. **[Efficiency](user-manual/06-efficiency.md)** — How driving legs and parked drain are measured, verified worked example, usable battery / tank calibration, units, editing or deleting individual points, and clearing history.
7. **[Vehicle Reports, Location, and Cameras](user-manual/07-vehicle-reports-location-and-cameras.md)** — **Vehicle Status** diagram (tires, openings, 12V, key fob, fluids), authenticated 3D **LOCATION** compass & Maps handoff, and **Surround View** 360° camera capture, dewarp, zoom, and privacy.
8. **[Garage and Personalization](user-manual/08-garage-and-personalization.md)** — Switching vehicles in **MY GARAGE**, nicknames, model silhouettes, factory paints, custom images, **Appearance**, **Screen transitions**, **Home Controls**, **Units & Region**, and per-vehicle vs. app-wide settings.
9. **[Schedules, Reminders, and Widgets](user-manual/09-schedules-reminders-and-widgets.md)** — **Pre-Warm** timers and calendar schedules, **Notifications & Guards** (Walk-Away, Evening Plug-In, 12V, TPMS, fluids/fob), Android battery & Bluetooth settings, and `4×2`, `2×2`, and `2×1` home-screen widgets.
10. **[Updates, Account, and Privacy](user-manual/10-updates-account-and-privacy.md)** — Update notifications and manual GitHub checks, on-device storage and network boundaries, **Lock app** vs. **Sign out**, and transferring safely to a new phone.
11. **[Troubleshooting and Reference](user-manual/11-troubleshooting-and-reference.md)** — Symptom-by-symptom recovery, glossary, icon key, FAQ, and a sanitized bug-report template.

---

## Quick safety essentials

- **Check observation age before acting:** A lock status reading with `3h · Cached` reflects what the car reported three hours ago. Tap **Live sync** on **Home** for a fresh reading.
- **Timeouts leave outcomes unknown:** Never assume a timed-out command succeeded or failed. Always verify with **Live sync** or inspect the car directly before retrying.
- **Enable saved access intentionally:** On the **Sign in** screen, **Save Login** saves only your email. Check **Use Biometrics** (Android 11+ with a secure lock) to save encrypted credentials for biometric unlock, schedules, `+10m` extensions, Trip Boost, guards, and widgets.
- **Check Trip Boost before signing out or uninstalling:** **Lock app** keeps saved logins and schedules intact. **Sign out** clears saved access, garage entries, schedules, and presets across all vehicles — and stops Trip Boost's 6:00 AM AC limit restore.

## Other editions & build guide

- **0.8.1** · [Full manual](user-manual/OpenGenesis-User-Manual-0.8.1.pdf) · [Quick start](user-manual/OpenGenesis-Quick-Start-0.8.1.pdf) · [Offline ZIP](user-manual/OpenGenesis-Manual-0.8.1.zip)

- [Build the manual from source](user-manual/BUILD.md)
- **Related repository docs:** [Installation](install.md) · [Compatibility](compatibility.md) · [Privacy](privacy.md) · [FAQ](faq.md) · [Security](../SECURITY.md) · [Third-party notices](../THIRD_PARTY.md)
