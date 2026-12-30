# OpenGenesis · Android owner preview 0.7.3

This page records the historical 0.7.3 preview. For 0.8.1, see the [installation guide](install.md) and [screen gallery](gallery.md). See [verified vehicles and commands](compatibility.md) before testing.

## Historical preview

- The splash and lock screens pair the OpenGenesis wordmark with a GV70 silhouette. Garage offers model profiles, paint and nicknames.
- Appearance and Home Controls customize surfaces and shortcuts. Check compact layouts, reset behavior and vehicle-specific actions after switching vehicles.
- Test preset pinning, delayed starts, schedule cancellation and widget assignments with the intended vehicle selected. Review Activity and Telemetry after each test.
- For Surround View, record whether the service returns a new image, a cached image or an unavailable response. Keep camera data private.

See the [owner guide](guide.md) for the controls and [release checklist](releases.md) for distribution requirements.

Only builds signed by the same certificate can update in place. See [release migration](../SECURITY.md#signing-and-verifying-an-owner-release) before changing signing keys.

## Owner security

Read [owner protection](../SECURITY.md#owner-protection) before enabling unattended features. Scheduled automation can run while locked. Notification commands require an unlocked device. Each widget command and vehicle unlock requires both an unlocked phone and a fresh strong biometric. Signing out clears local garage and scheduling data.

## What changed in 0.6.0-owner

- **Capability-Driven Multi-Vehicle Support:** Removed temporary Seat Heat Lab. Routes EV climate to `/ac/v2/evc/fatc/start|stop`, Gas GV70 climate to `/ac/v2/rcs/rsc/start|stop`, enables EV charging hubs on EV models only, and exposes remote heated seats strictly on capable Gen-3+ EVs and advertised ICE enrollments.
- **Confirmed Climate Countdown & Inline `+10m` Extended Climate:** Countdown timer waits for vehicle confirmation (`getRunningStatus` + live status) before ticking, displays a depleting `2dp` Satin Champagne underline bar directly beneath `Climate 78° · 7m 42s`, and puts `+10m` inline in the open center of the Home temperature strip (zero layout shift, zero confusing Cancel button). Also built into Presets (`10m` vs `20m`) and Cabin Climate.
- **Smart Charging Hub (Tap Home Range / Twin Lines):** Real `evc/charge/start`, `evc/charge/stop`, and `evc/charge/targetsoc/set` controls; smooth draggable Satin Champagne diamond limit gauge (`50%–100%` in 10% snapping detents) with `AC` / `DC` badge; one-tap `Trip Boost · 100%` with automatic next-morning revert; and real directional twin-line flow animations (**left → right** when charging, **right → left** in reverse when driving or unplugged with Climate on, **static** otherwise).
- **Passive Top-Down Vehicle Health (Tap Makalu Gray GV70 Hero):** Transparent alpha GV70 studio cutout with zero gray box; frameless 45° hairline leader lines anchored to large `23sp` TPMS PSI readouts (`FL / FR / RL / RR`), open window/tailgate indicators, centered text-only stacked caution list, and passive `12V Aux` / `Key Fob` / `Fluids` strip.
- **Real Live GPS & True 3D Isometric Compass (`LOCATION` Card):** Uses phone GPS + `TYPE_ROTATION_VECTOR` + `GeomagneticField` declination to continuously point a machined 3D Satin Champagne compass arrow toward the vehicle with live distance, cardinal direction, and 3-bar precision lock. Authenticate to show the compass, then authenticate again to open your default Maps app at the exact raw unrounded `lat, lon` pin (never geocoded). Uses passive `vehicleStatus.vehicleLocation.coord` first; only calls `findMyCar` on explicit user tap and halts immediately on any PIN/auth error.
- **Motion & Status Polish:** Satin Champagne perimeter snake around action buttons while commands are in flight, rotating Champagne fan while Climate runs, Champagne low-energy highlight (`≤ 20%` or `≤ 45 mi`), private ongoing notifications with inline `Extend +10m` / `Stop` controls, background Guards (`Walk-Away Bluetooth Guard`, `12V Battery Guard`, `Evening Plug-In Guard`), and real `4×2`, `2×2`, and `2×1` Android Home widgets.

## Developer build

Use JDK 17, Android SDK 35, Python 3.14 and the Gradle wrapper in the private preview checkout. The public demo does not include the owner module.

~~~sh
./gradlew -Powner :core:test :app:assembleDebug :app:lintDebug :owner:assembleDebug :owner:lintDebug
python -B -m unittest discover -s tools/community
~~~
