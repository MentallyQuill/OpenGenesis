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

## What has been verified

On a US **2025 Electrified GV70**, the owner verified sign-in, enrollment, dashboard reports, climate start and stop, and locking and unlocking. The service rejected remote seat heating. Other model years in that block remain untested.

The 2026 GV70 refresh starts a new row for both powertrains. The tested 2025 EV reports connected-service generation 2. The app reads the generation from enrollment because a display refresh alone cannot establish the API generation. Some [2017–2019 vehicles lost connected service after the 3G shutdown](https://owners.genesis.com/us/en/resources/connected-services/3g-wireless-service-update.html).

Remote seat control requires explicit advertised support from the vehicle enrollment (such as eligible connected service generation 3+ EVs or capable gasoline models). A seat status reading alone is not sufficient.

## Model-year references

The year blocks follow US model updates, including the [GV70](https://www.genesisnewsusa.com/models/2026-gv70/overview), [GV60](https://www.caranddriver.com/news/a63349500/2026-genesis-gv60-update/), [GV80](https://www.genesisnewsusa.com/models/2025-gv80), [G80](https://www.caranddriver.com/news/a46127408/2025-genesis-g80-revealed/) and [G90](https://www.genesisnewsusa.com/models/genesis-g90-2020). The [US Electrified G80 ended after 2024](https://www.caranddriver.com/news/a65616170/genesis-electrified-g80-discontinued/). These sources describe vehicle changes. Only owner testing establishes app compatibility.

## Android requirements

- **Android 8.0 or later** is required for the app (`ARM64` and `x86_64` for connected builds; the offline harness runs on any Android 8+ device or emulator).
- **US Genesis Connected Services account** with an enrolled vehicle and active remote-service entitlement is required for connected use.
- **Android 11 or later with a secure screen lock** enables saved sign-in. Older devices require manual login and disable remote unlock and location.
- **Strong biometrics** are required for each door unlock and home-screen widget command. A device PIN alone cannot approve those actions.

## Help expand vehicle support

[Follow the owner checklist and report your results](vehicle-testing.md). Successful checks and partial results both help us document support by model year and feature. Please send one report per vehicle and omit personal details.
