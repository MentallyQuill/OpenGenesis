# Vehicle and phone compatibility

See the [US model-year table](#us-model-year-table) for the current test record. The app recognizes G70, G80, G90, GV60, GV70 and GV80 model codes. Enrollment and the capabilities reported by the service determine which controls appear. Other regions are untested and unsupported.

## US model-year table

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

## US Home Rows in 0.9.1-alpha.2

These are offline-tested adapter paths. Hyundai and Kia vehicle and subscription coverage still needs field confirmation. The model-year table above records Genesis field testing only.

| Control | Genesis | Hyundai Bluelink | Kia Connect |
| --- | --- | --- | --- |
| Locate and Navigate | Status or Find My Car | Status or Find My Car | Last known position from vehicle information after optional sync |
| Flash Lights and Horn & Lights | Supported service route | Supported service route | Disabled pending a verified US route and confirmation response |
| Capture 360° | Existing camera flow | Requires positive camera evidence in enrollment | Requires the surround-view feature in vehicle configuration |
| Climate and locks | Enrollment and equipment | Enrollment and equipment | Vehicle configuration and enrollment |
| Charging and Trip Boost | Eligible EVs | Eligible EVs | EVs and eligible plug-in hybrids. Hybrid limit changes require explicit permission and both valid targets. |

Efficiency, Activity and Telemetry are read-only shortcuts on every powertrain. A routine status update cannot replace a newer timestamped GPS fix with an older fix. The app uses service data for the selected vehicle. Marking equipment installed cannot authorize a command. Hyundai camera fields vary and may be absent even on equipped vehicles. A missing camera button needs a redacted example of the service’s feature flags. A physical parking camera alone does not establish remote camera access. The app checks for a newer capture up to three times while authorization is valid. If a capture is unconfirmed, use **Read Cached** to check again without requesting another photo.

**Locate** unlocks the compass for one minute. Tap the location card again to open a map pin. **Navigate** requests directions to the same coordinates. For stale or undated positions, choose **Refresh GPS** or **Use last known** before routing. Dismiss the prompt to cancel. A routing app may end at a nearby road. Refresh GPS requests an update once. A service can return the same position again. The age label uses the fix timestamp, marks fixes stale after 15 minutes and shows unknown age without a usable timestamp.

### Surround View image quality

Select **Full** and tap **Save** to copy the original JPEG, PNG or WebP capture without re-encoding. Original files may include manufacturer metadata. Check it before sharing. **Wide** preserves the camera crop, while **Straight** corrects perspective at the same pixel dimensions. Crops and grids save as lossless PNG. Captures without camera layout information open in Full. There is no fixed file-size limit. If the phone cannot decode the full image, the app reports an error without reducing resolution.

### Field checks before claiming vehicle support

1. On a secured Android 11+ phone, record the make, model year, powertrain and service generation. Check available pins against equipment and enrollment. Disable location in the profile and confirm both shortcuts disappear. Restore it and check the saved layout.
2. Park in a known open spot. Authenticate, compare the pin with the parked car, then turn through four headings in portrait and landscape. Check distance as you approach. Deny phone location and check that the arrow disappears.
3. Compare the pin and navigation destination, including the browser fallback. With an old position, request one refresh and check the age. Switch vehicles, sign out and let authorization expire. Check that no previous vehicle position or image appears.
4. Use a previously saved camera capture to verify Full opens, pinch zoom reaches the edges, and the exported original matches the source bytes. Confirm individual PNG dimensions match the source crops.
5. With explicit owner approval in a safe location, check each enabled remote function once. Verify the physical result and command status, including a new camera timestamp. Never retry an ambiguous submission automatically. Record outcomes without VINs, images, credentials or coordinates.

## What has been verified

On a US **2025 Electrified GV70**, the owner verified sign-in, enrollment, dashboard reports, climate start and stop, and locking and unlocking. The service rejected remote seat heating. Other model years in that block remain untested.

The 2026 GV70 refresh starts a new row for both powertrains. The tested 2025 EV reports connected-service generation 2. The app reads the generation from enrollment because a display refresh alone cannot establish the API generation. Some [2017–2019 vehicles lost connected service after the 3G shutdown](https://owners.genesis.com/us/en/resources/connected-services/3g-wireless-service-update.html).

Remote seat control requires explicit advertised support from the vehicle enrollment (such as eligible connected service generation 3+ EVs or capable gasoline models). A seat status reading alone is not sufficient.

## Model-year references

The year blocks follow US model updates, including the [GV70](https://www.genesisnewsusa.com/models/2026-gv70/overview), [GV60](https://www.caranddriver.com/news/a63349500/2026-genesis-gv60-update/), [GV80](https://www.genesisnewsusa.com/models/2025-gv80), [G80](https://www.caranddriver.com/news/a46127408/2025-genesis-g80-revealed/) and [G90](https://www.genesisnewsusa.com/models/genesis-g90-2020). The [US Electrified G80 ended after 2024](https://www.caranddriver.com/news/a65616170/genesis-electrified-g80-discontinued/). These sources describe vehicle changes. Only owner testing establishes app compatibility.

## Android requirements

- **Android 8.0 or later** is required for the app (`ARM64` and `x86_64` for connected builds; the offline harness runs on any Android 8+ device or emulator).
- **US Genesis Connected Services, Hyundai Bluelink or Kia Connect account** with an enrolled vehicle and active remote-service entitlement is required for connected use.
- **Android 11 or later with a secure screen lock** enables saved sign-in. Older devices require manual login and disable remote unlock and location.
- **Strong biometrics** are required for each door unlock and home-screen widget command. A device PIN alone cannot approve those actions.

## Help expand vehicle support

[Follow the owner checklist and report your results](vehicle-testing.md). Successful checks and partial results both help us document support by model year and feature. Please send one report per vehicle and omit personal details.
